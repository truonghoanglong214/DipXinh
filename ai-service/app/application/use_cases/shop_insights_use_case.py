"""Use case: AI Business & Financial Insights for Shop Dashboard."""

from __future__ import annotations

import json

from app.application.ports.llm_port import LlmProviderPort
from app.domain.models import ShopInsightsInput, ShopInsightsOutput
from app.domain.policies import build_insights_system_prompt, coerce_str_list, parse_json_payload


class ShopInsightsUseCase:
    def __init__(self, llm: LlmProviderPort) -> None:
        self._llm = llm

    async def execute(self, payload: ShopInsightsInput) -> ShopInsightsOutput:
        analytics_json = json.dumps(payload.analytics or {}, ensure_ascii=False)
        user_text = (
            f"Cửa hàng: {payload.shop_name}\n"
            f"Kỳ phân tích: {payload.from_date} đến {payload.to_date}\n"
            f"Số liệu tổng hợp (không có PII):\n{analytics_json}\n"
        )
        response = await self._llm.generate_json(
            system_prompt=build_insights_system_prompt(),
            user_text=user_text,
            images=[],
        )
        parsed = parse_json_payload(response.text)

        return ShopInsightsOutput(
            headline=str(
                parsed.get("headline") or f"Tổng quan kinh doanh từ {payload.from_date} đến {payload.to_date}"
            ).strip()[:300],
            highlights=coerce_str_list(parsed.get("highlights"), max_items=4),
            risks=coerce_str_list(parsed.get("risks"), max_items=4),
            recommended_actions=coerce_str_list(parsed.get("recommendedActions"), max_items=5),
            model=self._llm.model_name,
        )
