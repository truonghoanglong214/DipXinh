"""Use case: AI Copilot reply drafts for Shop Inbox staff."""

from __future__ import annotations

from app.application.ports.llm_port import LlmProviderPort
from app.domain.models import ChatTurn, StylistCopilotOutput
from app.domain.policies import build_copilot_system_prompt, coerce_str_list, parse_json_payload


class StylistCopilotUseCase:
    def __init__(self, llm: LlmProviderPort) -> None:
        self._llm = llm

    async def execute(
        self,
        shop_name: str,
        shop_persona: str | None,
        history: list[ChatTurn],
    ) -> StylistCopilotOutput:
        transcript = "\n".join(f"[{t.sender_type}]: {t.body}" for t in history[-15:])
        response = await self._llm.generate_json(
            system_prompt=build_copilot_system_prompt(shop_name, shop_persona),
            user_text=f"Lịch sử hội thoại:\n{transcript}",
            images=[],
        )
        parsed = parse_json_payload(response.text)
        return StylistCopilotOutput(
            conversation_summary=str(parsed.get("conversationSummary") or "").strip()[:300],
            suggested_replies=coerce_str_list(parsed.get("suggestedReplies"), max_items=3),
        )
