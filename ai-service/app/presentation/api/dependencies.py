"""FastAPI dependencies: constant-time service-key auth and Composition Root DI."""

from __future__ import annotations

import hmac

from fastapi import Depends, Header, HTTPException, Request, status

from app.application.use_cases.shop_insights_use_case import ShopInsightsUseCase
from app.application.use_cases.stylist_copilot_use_case import StylistCopilotUseCase
from app.application.use_cases.stylist_reply_use_case import StylistReplyUseCase
from app.application.use_cases.triage_ticket_use_case import TriageTicketUseCase
from app.infrastructure.config.settings import Settings
from app.infrastructure.llm.gemini_llm_adapter import GeminiLlmAdapter
from app.infrastructure.tools.http_shop_tools_adapter import HttpShopToolsAdapter


def get_settings(request: Request) -> Settings:
    return request.app.state.settings


def require_internal_service_key(
    x_internal_service_key: str | None = Header(default=None, alias="X-Internal-Service-Key"),
    settings: Settings = Depends(get_settings),
) -> None:
    expected = (settings.ai_internal_service_key or "").strip()
    provided = (x_internal_service_key or "").strip()
    if not expected or not provided or not hmac.compare_digest(expected, provided):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid or missing X-Internal-Service-Key",
        )


def get_triage_use_case(settings: Settings = Depends(get_settings)) -> TriageTicketUseCase:
    return TriageTicketUseCase(GeminiLlmAdapter(settings))


def get_insights_use_case(settings: Settings = Depends(get_settings)) -> ShopInsightsUseCase:
    return ShopInsightsUseCase(GeminiLlmAdapter(settings))


def get_stylist_reply_use_case(settings: Settings = Depends(get_settings)) -> StylistReplyUseCase:
    return StylistReplyUseCase(GeminiLlmAdapter(settings), HttpShopToolsAdapter(settings))


def get_stylist_copilot_use_case(settings: Settings = Depends(get_settings)) -> StylistCopilotUseCase:
    return StylistCopilotUseCase(GeminiLlmAdapter(settings))
