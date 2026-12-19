"""Use case: AI Auto-Triage for Shop -> Platform Admin Support Tickets."""

from __future__ import annotations

import json

from app.application.ports.llm_port import LlmProviderPort
from app.domain.models import TriageTicketInput, TriageTicketOutput
from app.domain.policies import (
    build_triage_system_prompt,
    clamp_confidence,
    normalize_category,
    normalize_priority,
    parse_json_payload,
)


class TriageTicketUseCase:
    def __init__(self, llm: LlmProviderPort) -> None:
        self._llm = llm

    async def execute(self, payload: TriageTicketInput) -> TriageTicketOutput:
        diagnostics_json = json.dumps(payload.diagnostics or {}, ensure_ascii=False)
        user_text = (
            f"Mã ticket: {payload.ticket_code}\n"
            f"Cửa hàng: {payload.shop_name}\n"
            f"Danh mục shop chọn: {payload.category}\n"
            f"Mức ưu tiên shop chọn: {payload.priority}\n"
            f"Trang phát sinh: {payload.page_url or 'N/A'}\n"
            f"Tiêu đề: {payload.subject}\n"
            f"Mô tả chi tiết:\n{payload.description}\n"
            f"Thông số chẩn đoán shop (không có PII):\n{diagnostics_json}\n"
        )
        response = await self._llm.generate_json(
            system_prompt=build_triage_system_prompt(),
            user_text=user_text,
            images=payload.images,
        )
        parsed = parse_json_payload(response.text)

        return TriageTicketOutput(
            suggested_priority=normalize_priority(parsed.get("suggestedPriority"), fallback=payload.priority),
            suggested_category=normalize_category(parsed.get("suggestedCategory"), fallback=payload.category),
            summary=str(parsed.get("summary") or payload.subject).strip()[:400],
            suspected_root_cause=str(parsed.get("suspectedRootCause") or "Chưa đủ dữ liệu xác định nguyên nhân.").strip()[:500],
            draft_reply=str(
                parsed.get("draftReply")
                or f"Chào {payload.shop_name}, đội ngũ DịpXinh đã tiếp nhận yêu cầu {payload.ticket_code} và đang kiểm tra."
            ).strip()[:1200],
            confidence=clamp_confidence(parsed.get("confidence")),
            model=self._llm.model_name,
        )
