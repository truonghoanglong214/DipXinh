"""Shop business & financial AI insights router."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.application.use_cases.shop_insights_use_case import ShopInsightsUseCase
from app.presentation.api.dependencies import get_insights_use_case, require_internal_service_key
from app.presentation.api.schemas import ShopInsightsRequestDto, ShopInsightsResponseDto

router = APIRouter(
    prefix="/internal/v1/insights",
    tags=["insights"],
    dependencies=[Depends(require_internal_service_key)],
)


@router.post("/shop", response_model=ShopInsightsResponseDto)
async def shop_insights(
    dto: ShopInsightsRequestDto,
    use_case: ShopInsightsUseCase = Depends(get_insights_use_case),
) -> ShopInsightsResponseDto:
    result = await use_case.execute(dto.to_domain())
    return ShopInsightsResponseDto(
        headline=result.headline,
        highlights=result.highlights,
        risks=result.risks,
        recommendedActions=result.recommended_actions,
        model=result.model,
    )
