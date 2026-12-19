"""Use case: Multimodal AI Stylist & Outfit Concierge with bounded read-only tool loop."""

from __future__ import annotations

from typing import Any

from app.application.ports.llm_port import LlmProviderPort
from app.application.ports.shop_tools_port import ShopToolsPort
from app.domain.exceptions import ShopToolError
from app.domain.models import StylistCard, StylistReplyOutput, StylistRequest
from app.domain.policies import (
    build_stylist_system_prompt,
    extract_product_ids_from_tool_result,
    filter_grounded_cards,
    parse_json_payload,
)

MAX_TOOL_ITERATIONS = 4

TOOL_DECLARATIONS: list[dict[str, Any]] = [
    {
        "name": "get_shop_context",
        "description": "Lấy thông tin cửa hàng, giờ mở cửa, phí ship, chính sách đệm giặt ủi và ân hạn trả trễ.",
        "parameters": {"type": "OBJECT", "properties": {}},
    },
    {
        "name": "search_catalog",
        "description": "Tìm sản phẩm đang mở bán/cho thuê công khai của đúng cửa hàng này.",
        "parameters": {
            "type": "OBJECT",
            "properties": {
                "query": {"type": "STRING", "description": "Từ khóa tiếng Việt mô tả kiểu dáng/dịp/chất liệu"},
                "mode": {"type": "STRING", "description": "RENT, BUY, hoặc ANY"},
                "maxBudget": {"type": "NUMBER", "description": "Ngân sách tối đa (VND)"},
                "size": {"type": "STRING"},
                "color": {"type": "STRING"},
                "limit": {"type": "INTEGER"},
            },
        },
    },
    {
        "name": "check_availability",
        "description": "Kiểm tra số lượng tồn thuê theo lịch sweep-line thật và tồn kho bán cho các variantIds.",
        "parameters": {
            "type": "OBJECT",
            "properties": {
                "variantIds": {"type": "ARRAY", "items": {"type": "STRING"}},
                "pickupAt": {"type": "STRING", "description": "ISO-8601 timestamp nhận đồ"},
                "returnDueAt": {"type": "STRING", "description": "ISO-8601 timestamp trả đồ"},
            },
            "required": ["variantIds"],
        },
    },
    {
        "name": "get_fitting_slots",
        "description": "Xem các khung giờ thử đồ còn trống tại cửa hàng theo ngày (YYYY-MM-DD).",
        "parameters": {
            "type": "OBJECT",
            "properties": {
                "date": {"type": "STRING", "description": "YYYY-MM-DD"},
            },
        },
    },
    {
        "name": "lookup_order",
        "description": "Tra cứu trạng thái đơn hàng an toàn (bắt buộc đúng mã đơn và số điện thoại khách).",
        "parameters": {
            "type": "OBJECT",
            "properties": {
                "orderCode": {"type": "STRING"},
                "phone": {"type": "STRING"},
            },
            "required": ["orderCode", "phone"],
        },
    },
]


class StylistReplyUseCase:
    def __init__(self, llm: LlmProviderPort, tools: ShopToolsPort) -> None:
        self._llm = llm
        self._tools = tools

    async def execute(self, req: StylistRequest) -> StylistReplyOutput:
        system_prompt = build_stylist_system_prompt(
            shop_name=req.shop_name,
            shop_persona=req.shop_persona,
            current_date_iso=req.current_date_iso,
        )

        messages: list[dict[str, Any]] = []
        for idx, turn in enumerate(req.history[-12:]):
            role = "model" if turn.sender_type in {"AI_STYLIST", "SHOP_STAFF"} else "user"
            parts: list[dict[str, Any]] = [{"text": turn.body or ""}]
            is_last_customer = idx == len(req.history[-12:]) - 1 and role == "user"
            if is_last_customer and req.images:
                for img in req.images[:2]:
                    parts.append({"inlineData": {"mimeType": img.mime_type, "data": img.data_base64}})
            messages.append({"role": role, "parts": parts})

        if not messages:
            messages.append({"role": "user", "parts": [{"text": "Xin chào"}]})

        tools_called: list[str] = []
        verified_product_ids: set[str] = set()
        final_text = ""

        for _ in range(MAX_TOOL_ITERATIONS):
            response = await self._llm.generate_with_tools(
                system_prompt=system_prompt,
                messages=messages,
                tool_declarations=TOOL_DECLARATIONS,
            )
            if not response.tool_calls:
                final_text = response.text
                break

            model_parts: list[dict[str, Any]] = []
            response_parts: list[dict[str, Any]] = []
            for call in response.tool_calls[:5]:
                tools_called.append(call.name)
                model_parts.append({"functionCall": {"name": call.name, "args": call.args or {}}})
                tool_result = await self._dispatch_tool(req.shop_id, call.name, call.args or {})
                verified_product_ids.update(extract_product_ids_from_tool_result(call.name, tool_result))
                response_parts.append(
                    {
                        "functionResponse": {
                            "name": call.name,
                            "response": {"result": tool_result},
                        }
                    }
                )
            messages.append({"role": "model", "parts": model_parts})
            messages.append({"role": "user", "parts": response_parts})
        else:
            last = await self._llm.generate_with_tools(
                system_prompt=system_prompt,
                messages=messages,
                tool_declarations=[],
            )
            final_text = last.text

        parsed = parse_json_payload(final_text)
        reply_text = str(parsed.get("replyText") or final_text or "Dạ shop đã nhận tin nhắn, chị chờ một chút để nhân viên hỗ trợ nhé!").strip()
        raw_cards = parsed.get("cards") if isinstance(parsed.get("cards"), list) else []
        parsed_cards: list[StylistCard] = []
        for item in raw_cards[:5]:
            if not isinstance(item, dict) or not item.get("productId"):
                continue
            parsed_cards.append(
                StylistCard(
                    product_id=str(item["productId"]),
                    variant_id=str(item["variantId"]) if item.get("variantId") else None,
                    title=str(item.get("title") or "").strip(),
                    image_url=str(item["imageUrl"]).strip() if item.get("imageUrl") else None,
                    size_label=str(item["sizeLabel"]).strip() if item.get("sizeLabel") else None,
                    color_label=str(item["colorLabel"]).strip() if item.get("colorLabel") else None,
                    price_label=str(item["priceLabel"]).strip() if item.get("priceLabel") else None,
                    availability_label=str(item["availabilityLabel"]).strip() if item.get("availabilityLabel") else None,
                    reason=str(item["reason"]).strip() if item.get("reason") else None,
                )
            )

        grounded_cards = filter_grounded_cards(parsed_cards, verified_product_ids)
        handoff_suggested = bool(parsed.get("handoffSuggested", False))
        summary = str(parsed.get("conversationSummary") or "").strip()[:300]

        return StylistReplyOutput(
            reply_text=reply_text,
            cards=grounded_cards,
            handoff_suggested=handoff_suggested,
            conversation_summary=summary,
            tools_called=tools_called,
            model=self._llm.model_name,
        )

    async def _dispatch_tool(self, shop_id: str, name: str, args: dict[str, Any]) -> Any:
        try:
            if name == "get_shop_context":
                return await self._tools.get_context(shop_id)
            if name == "search_catalog":
                return await self._tools.search_catalog(shop_id, args)
            if name == "check_availability":
                return await self._tools.check_availability(shop_id, args)
            if name == "get_fitting_slots":
                return await self._tools.get_fitting_slots(shop_id, args.get("date"))
            if name == "lookup_order":
                return await self._tools.lookup_order(
                    shop_id,
                    str(args.get("orderCode") or ""),
                    str(args.get("phone") or ""),
                )
            return {"error": f"Unknown tool: {name}"}
        except ShopToolError as exc:
            return {"error": str(exc), "statusCode": exc.status_code}
