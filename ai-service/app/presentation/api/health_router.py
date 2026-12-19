"""Health check endpoint (public inside Docker network)."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.infrastructure.config.settings import Settings
from app.presentation.api.dependencies import get_settings

router = APIRouter(tags=["health"])


@router.get("/health")
async def health(settings: Settings = Depends(get_settings)) -> dict:
    return {
        "status": "ok",
        "provider": "gemini",
        "model": settings.gemini_model,
        "configured": settings.is_configured,
    }
