"""Storefront AI Stylist Concierge & Shop Staff Copilot router."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.application.use_cases.stylist_copilot_use_case import StylistCopilotUseCase
from app.application.use_cases.stylist_reply_use_case import StylistReplyUseCase
from app.domain.models import ChatTurn
from app.presentation.api.dependencies import (
    get_stylist_copilot_use_case,
    get_stylist_reply_use_case,
    require_internal_service_key,
)
from app.presentation.api.schemas import (
    StylistCardDto,
    StylistCopilotRequestDto,
    StylistCopilotResponseDto,
    StylistReplyRequestDto,
    StylistReplyResponseDto,
)

router = APIRouter(
    prefix="/internal/v1/stylist",
    tags=["stylist"],
    dependencies=[Depends(require_internal_service_key)],
)


@router.post("/reply", response_model=StylistReplyResponseDto)
async def stylist_reply(
    dto: StylistReplyRequestDto,
    use_case: StylistReplyUseCase = Depends(get_stylist_reply_use_case),
) -> StylistReplyResponseDto:
    result = await use_case.execute(dto.to_domain())
    return StylistReplyResponseDto(
        replyText=result.reply_text,
        cards=[StylistCardDto.from_domain(c) for c in result.cards],
        handoffSuggested=result.handoff_suggested,
        conversationSummary=result.conversation_summary,
        toolsCalled=result.tools_called,
        model=result.model,
    )


@router.post("/copilot", response_model=StylistCopilotResponseDto)
async def stylist_copilot(
    dto: StylistCopilotRequestDto,
    use_case: StylistCopilotUseCase = Depends(get_stylist_copilot_use_case),
) -> StylistCopilotResponseDto:
    result = await use_case.execute(
        shop_name=dto.shopName,
        shop_persona=dto.shopPersona,
        history=[ChatTurn(sender_type=t.senderType, body=t.body) for t in dto.history],
    )
    return StylistCopilotResponseDto(
        conversationSummary=result.conversation_summary,
        suggestedReplies=result.suggested_replies,
    )
