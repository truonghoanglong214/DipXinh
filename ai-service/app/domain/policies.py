"""Domain policies, validation, anti-hallucination card filtering, and prompt templates (stdlib only)."""

from __future__ import annotations

import json
import re
from typing import Any

from app.domain.models import StylistCard

VALID_PRIORITIES = frozenset({"LOW", "MEDIUM", "HIGH", "URGENT"})
VALID_CATEGORIES = frozenset(
    {"BUG_SYSTEM", "BILLING_SAAS", "ORDER_PAYMENT", "ACCOUNT_ACCESS", "FEATURE_REQUEST", "OTHER"}
)

_CODE_FENCE_RE = re.compile(r"^```(?:json)?\s*(.*?)\s*```$", re.DOTALL | re.IGNORECASE)


def parse_json_payload(raw_text: str) -> dict[str, Any]:
    """Parse JSON from raw LLM output, tolerating ```json markdown fences or extra prose."""
    cleaned = (raw_text or "").strip()
    if not cleaned:
        return {}
    match = _CODE_FENCE_RE.match(cleaned)
    if match:
        cleaned = match.group(1).strip()
    try:
        parsed = json.loads(cleaned)
        return parsed if isinstance(parsed, dict) else {}
    except json.JSONDecodeError:
        start = cleaned.find("{")
        end = cleaned.rfind("}")
        if start != -1 and end > start:
            try:
                parsed = json.loads(cleaned[start : end + 1])
                return parsed if isinstance(parsed, dict) else {}
            except json.JSONDecodeError:
                return {}
        return {}


def normalize_priority(value: Any, fallback: str = "MEDIUM") -> str:
    candidate = str(value or "").strip().upper()
    if candidate in VALID_PRIORITIES:
        return candidate
    fb = str(fallback or "MEDIUM").strip().upper()
    return fb if fb in VALID_PRIORITIES else "MEDIUM"


def normalize_category(value: Any, fallback: str = "OTHER") -> str:
    candidate = str(value or "").strip().upper()
    if candidate in VALID_CATEGORIES:
        return candidate
    fb = str(fallback or "OTHER").strip().upper()
    return fb if fb in VALID_CATEGORIES else "OTHER"


def clamp_confidence(value: Any) -> float:
    try:
        num = float(value)
    except (TypeError, ValueError):
        return 0.5
    return max(0.0, min(1.0, round(num, 2)))


def filter_grounded_cards(cards: list[StylistCard], verified_product_ids: set[str]) -> list[StylistCard]:
    """Strip any product card whose product_id was never returned by ShopToolsPort for this shop."""
    if not verified_product_ids:
        return []
    return [card for card in cards if card.product_id and card.product_id in verified_product_ids]


def extract_product_ids_from_tool_result(tool_name: str, result: Any) -> set[str]:
    """Collect verified productId values from catalog/availability tool responses."""
    ids: set[str] = set()
    if tool_name in {"search_catalog", "check_availability"} and isinstance(result, list):
        for item in result:
            if isinstance(item, dict):
                pid = item.get("productId")
                if pid:
                    ids.add(str(pid))
    return ids


def coerce_str_list(value: Any, max_items: int = 5) -> list[str]:
    if not isinstance(value, list):
        return []
    items = [str(x).strip() for x in value if str(x).strip()]
    return items[:max_items]


def build_triage_system_prompt() -> str:
    return (
        "Bạn là chuyên gia kỹ thuật & chăm sóc khách hàng của nền tảng SaaS thời trang DịpXinh.\n"
        "Hãy phân tích ticket hỗ trợ từ chủ cửa hàng (kèm ảnh chụp màn hình và thông số sức khỏe shop nếu có).\n"
        "BẮT BUỘC trả về JSON hợp lệ theo schema:\n"
        "{\n"
        '  "suggestedPriority": "LOW | MEDIUM | HIGH | URGENT",\n'
        '  "suggestedCategory": "BUG_SYSTEM | BILLING_SAAS | ORDER_PAYMENT | ACCOUNT_ACCESS | FEATURE_REQUEST | OTHER",\n'
        '  "summary": "Tóm tắt 1-2 câu ngắn gọn bằng tiếng Việt",\n'
        '  "suspectedRootCause": "Nguyên nhân nghi ngờ ngắn gọn (không bịa đặt)",\n'
        '  "draftReply": "Bản nháp phản hồi lịch sự, chuyên nghiệp bằng tiếng Việt gửi cho shop",\n'
        '  "confidence": 0.0\n'
        "}\n"
        "Chỉ trả về JSON, không thêm markdown."
    )


def build_insights_system_prompt() -> str:
    return (
        "Bạn là cố vấn tài chính & vận hành cho chủ cửa hàng thời trang bán & cho thuê DịpXinh.\n"
        "Chỉ dựa trên số liệu thật được cung cấp (tuyệt đối không bịa số).\n"
        "Trả về JSON hợp lệ bằng tiếng Việt:\n"
        "{\n"
        '  "headline": "Một câu nhận định nổi bật nhất kỳ này",\n'
        '  "highlights": ["Tối đa 3 điểm tích cực có kèm số liệu"],\n'
        '  "risks": ["Tối đa 3 rủi ro về cọc, trễ hạn, dòng tiền hoặc tồn đọng"],\n'
        '  "recommendedActions": ["Tối đa 4 hành động cụ thể chủ shop nên làm ngay"]\n'
        "}\n"
        "Chỉ trả về JSON."
    )


def build_stylist_system_prompt(shop_name: str, shop_persona: str | None, current_date_iso: str | None) -> str:
    persona_block = f"\nPhong cách tư vấn riêng của shop: {shop_persona}\n" if shop_persona else ""
    date_block = f"\nNgày hiện tại (UTC/ISO): {current_date_iso}\n" if current_date_iso else ""
    return (
        f"Bạn là AI Stylist & Tư vấn viên thời trang chuyên nghiệp của cửa hàng '{shop_name}' trên DịpXinh."
        f"{persona_block}{date_block}\n"
        "QUY TẮC BẮT BUỘC:\n"
        "1. Luôn gọi công cụ (tools) để kiểm tra dữ liệu THẬT trước khi gợi ý sản phẩm, giá, lịch trống thuê hoặc tra cứu đơn hàng.\n"
        "2. Tuyệt đối KHÔNG bịa mã sản phẩm, giá thuê, số lượng còn trống hoặc trạng thái đơn hàng.\n"
        "3. Khi khách hỏi gợi ý đồ hoặc gửi ảnh phong cách, hãy gọi search_catalog (và check_availability nếu khách có ngày thuê).\n"
        "4. Khi khách muốn tra cứu đơn hàng, BẮT BUỘC cần cả mã đơn và số điện thoại rồi mới gọi lookup_order.\n"
        "5. Nếu khách yêu cầu gặp nhân viên thật, khiếu nại nhạy cảm hoặc vượt quá phạm vi tư vấn, đặt handoffSuggested = true.\n"
        "6. Khi kết thúc câu trả lời, BẮT BUỘC trả về JSON hợp lệ:\n"
        "{\n"
        '  "replyText": "Câu trả lời thân thiện bằng tiếng Việt",\n'
        '  "cards": [\n'
        '    {"productId": "...", "variantId": "...", "title": "...", "imageUrl": "...", "sizeLabel": "...", "colorLabel": "...", "priceLabel": "...", "availabilityLabel": "...", "reason": "..."}\n'
        "  ],\n"
        '  "handoffSuggested": false,\n'
        '  "conversationSummary": "Tóm tắt nhu cầu khách hàng dưới 160 ký tự"\n'
        "}"
    )


def build_copilot_system_prompt(shop_name: str, shop_persona: str | None) -> str:
    persona_block = f" Phong cách shop: {shop_persona}." if shop_persona else ""
    return (
        f"Bạn là trợ lý AI Copilot nội bộ giúp nhân viên cửa hàng '{shop_name}' trả lời khách nhanh và lịch sự.{persona_block}\n"
        "Dựa vào lịch sử hội thoại, trả về JSON hợp lệ bằng tiếng Việt:\n"
        "{\n"
        '  "conversationSummary": "Tóm tắt ngắn gọn nhu cầu/tình trạng khách hàng",\n'
        '  "suggestedReplies": ["2 đến 3 câu trả lời ngắn gọn, tự nhiên để nhân viên gửi ngay"]\n'
        "}"
    )
