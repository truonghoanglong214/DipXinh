"""Pure unit tests for domain policies and application use cases (using Fake Ports)."""

from __future__ import annotations

import pytest

from app.application.use_cases.shop_insights_use_case import ShopInsightsUseCase
from app.application.use_cases.stylist_copilot_use_case import StylistCopilotUseCase
from app.application.use_cases.stylist_reply_use_case import StylistReplyUseCase
from app.application.use_cases.triage_ticket_use_case import TriageTicketUseCase
from app.domain.models import (
    ChatTurn,
    ImageAttachment,
    LlmResponse,
    LlmToolCall,
    ShopInsightsInput,
    StylistCard,
    StylistRequest,
    TriageTicketInput,
)
from app.domain.policies import filter_grounded_cards, parse_json_payload


class FakeShopToolsPort:
    def __init__(self) -> None:
        self.calls: list[tuple[str, str, dict]] = []

    async def get_context(self, shop_id: str) -> dict:
        self.calls.append(("get_context", shop_id, {}))
        return {"shopId": shop_id, "shopName": "Atelier Lụa", "businessHours": "{\"open\":\"09:00\",\"close\":\"21:00\"}"}

    async def search_catalog(self, shop_id: str, params: dict) -> list[dict]:
        self.calls.append(("search_catalog", shop_id, params))
        return [
            {
                "productId": "prod-valid-1",
                "title": "Áo Dài Sen Hồng",
                "variants": [{"variantId": "var-1", "sizeLabel": "S", "colorLabel": "Hồng", "rentalBasePrice": 500000}],
            }
        ]

    async def check_availability(self, shop_id: str, params: dict) -> list[dict]:
        self.calls.append(("check_availability", shop_id, params))
        return [{"variantId": "var-1", "productId": "prod-valid-1", "rentalAvailableQuantity": 2}]

    async def get_fitting_slots(self, shop_id: str, date: str | None = None) -> dict:
        self.calls.append(("get_fitting_slots", shop_id, {"date": date}))
        return {"date": date or "2026-12-20", "slots": []}

    async def lookup_order(self, shop_id: str, order_code: str, phone: str) -> dict:
        self.calls.append(("lookup_order", shop_id, {"orderCode": order_code, "phone": phone}))
        return {"orderCode": order_code, "status": "CONFIRMED"}


class FakeLlmPort:
    def __init__(self, responses: list[LlmResponse]) -> None:
        self._responses = list(responses)
        self.received_calls = 0

    @property
    def model_name(self) -> str:
        return "fake-gemini-model"

    async def generate_json(self, system_prompt: str, user_text: str, images: list[ImageAttachment]) -> LlmResponse:
        self.received_calls += 1
        return self._responses.pop(0)

    async def generate_with_tools(
        self,
        system_prompt: str,
        messages: list[dict],
        tool_declarations: list[dict],
    ) -> LlmResponse:
        self.received_calls += 1
        return self._responses.pop(0)


def test_parse_json_payload_handles_markdown_fences() -> None:
    raw = "```json\n{\"suggestedPriority\": \"HIGH\", \"confidence\": 0.92}\n```"
    parsed = parse_json_payload(raw)
    assert parsed["suggestedPriority"] == "HIGH"
    assert parsed["confidence"] == 0.92


def test_filter_grounded_cards_strips_unverified_products() -> None:
    cards = [
        StylistCard(product_id="prod-valid-1", variant_id="var-1", title="Áo Dài Sen Hồng"),
        StylistCard(product_id="prod-hallucinated-999", variant_id="var-999", title="Đầm Bịa"),
    ]
    kept = filter_grounded_cards(cards, verified_product_ids={"prod-valid-1"})
    assert [c.product_id for c in kept] == ["prod-valid-1"]


async def test_triage_ticket_use_case_validates_priority_and_category() -> None:
    llm = FakeLlmPort([
        LlmResponse(
            text='{"suggestedPriority":"INVALID","suggestedCategory":"BUG_SYSTEM","summary":"Lỗi tải trang","suspectedRootCause":"500 backend","draftReply":"Shop chờ chút nhé","confidence":1.4}'
        )
    ])
    use_case = TriageTicketUseCase(llm)
    res = await use_case.execute(
        TriageTicketInput(
            ticket_code="TK-001",
            shop_name="Atelier Lụa",
            category="BUG_SYSTEM",
            priority="MEDIUM",
            subject="Không tải được đơn hàng",
            description="Bấm vào bị trắng trang",
            page_url="/dashboard/atelier/orders",
            diagnostics={"failedOutbox24h": 2},
            images=[],
        )
    )
    assert res.suggested_priority == "MEDIUM"  # fallback from invalid
    assert res.suggested_category == "BUG_SYSTEM"
    assert res.confidence == 1.0  # clamped <= 1.0
    assert res.model == "fake-gemini-model"


async def test_shop_insights_use_case_returns_structured_output() -> None:
    llm = FakeLlmPort([
        LlmResponse(
            text='{"headline":"Doanh thu tăng 18%","highlights":["Thuê áo dài tăng mạnh"],"risks":["2 đơn sắp quá hạn cọc"],"recommendedActions":["Nhắc khách trả đồ trước 24h"]}'
        )
    ])
    use_case = ShopInsightsUseCase(llm)
    res = await use_case.execute(
        ShopInsightsInput(
            shop_name="Atelier Lụa",
            from_date="2026-12-01",
            to_date="2026-12-19",
            analytics={"totalRevenue": 15000000, "overdueDepositOrdersCount": 2},
        )
    )
    assert res.headline == "Doanh thu tăng 18%"
    assert len(res.highlights) == 1
    assert len(res.risks) == 1
    assert len(res.recommended_actions) == 1


async def test_stylist_reply_runs_tool_loop_and_filters_ungrounded_cards() -> None:
    tools = FakeShopToolsPort()
    llm = FakeLlmPort([
        LlmResponse(
            text="",
            tool_calls=[
                LlmToolCall(name="search_catalog", args={"query": "ao dai sen", "mode": "RENT"}),
            ],
        ),
        LlmResponse(
            text='{"replyText":"Mình gợi ý mẫu Áo Dài Sen Hồng size S đang còn lịch nhé!","cards":[{"productId":"prod-valid-1","variantId":"var-1","title":"Áo Dài Sen Hồng","priceLabel":"500.000đ/3 ngày","availabilityLabel":"Còn trống","reason":"Hợp đi tiệc"},{"productId":"prod-evil-other-shop","variantId":"var-x","title":"Đồ shop khác"}],"handoffSuggested":false,"conversationSummary":"Khách hỏi thuê áo dài sen hồng"}'
        ),
    ])
    use_case = StylistReplyUseCase(llm, tools)
    result = await use_case.execute(
        StylistRequest(
            shop_id="shop-a",
            shop_name="Atelier Lụa",
            shop_persona="Xưng em/chị",
            history=[ChatTurn(sender_type="CUSTOMER", body="Tư vấn áo dài hồng")],
            images=[],
        )
    )
    assert "search_catalog" in result.tools_called
    assert len(result.cards) == 1
    assert result.cards[0].product_id == "prod-valid-1"
    assert all(call[1] == "shop-a" for call in tools.calls)
    assert result.handoff_suggested is False


async def test_stylist_copilot_returns_summary_and_drafts() -> None:
    llm = FakeLlmPort([
        LlmResponse(
            text='{"conversationSummary":"Khách muốn thuê váy đỏ size M","suggestedReplies":["Dạ shop kiểm tra mẫu đỏ size M giúp chị ngay ạ!","Chị cho shop xin ngày lấy đồ để kiểm lịch nhé."]}'
        )
    ])
    use_case = StylistCopilotUseCase(llm)
    res = await use_case.execute(
        shop_name="Atelier Lụa",
        shop_persona=None,
        history=[ChatTurn(sender_type="CUSTOMER", body="Còn váy đỏ size M không shop?")],
    )
    assert "size M" in res.conversation_summary
    assert len(res.suggested_replies) == 2
