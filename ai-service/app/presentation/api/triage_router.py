"""Support ticket AI auto-triage router."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.application.use_cases.triage_ticket_use_case import TriageTicketUseCase
from app.presentation.api.dependencies import get_triage_use_case, require_internal_service_key
from app.presentation.api.schemas import TriageTicketRequestDto, TriageTicketResponseDto

router = APIRouter(
    prefix="/internal/v1/triage",
    tags=["triage"],
    dependencies=[Depends(require_internal_service_key)],
)


@router.post("/ticket", response_model=TriageTicketResponseDto)
async def triage_ticket(
    dto: TriageTicketRequestDto,
    use_case: TriageTicketUseCase = Depends(get_triage_use_case),
) -> TriageTicketResponseDto:
    result = await use_case.execute(dto.to_domain())
    return TriageTicketResponseDto(
        suggestedPriority=result.suggested_priority,
        suggestedCategory=result.suggested_category,
        summary=result.summary,
        suspectedRootCause=result.suspected_root_cause,
        draftReply=result.draft_reply,
        confidence=result.confidence,
        model=result.model,
    )
