"""FastAPI application factory and error handling."""

from __future__ import annotations

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from app.domain.exceptions import AiProviderError, ShopToolError
from app.infrastructure.config.settings import Settings
from app.presentation.api import health_router, insights_router, stylist_router, triage_router


def create_app(settings: Settings | None = None) -> FastAPI:
    app = FastAPI(title="DipXinh AI Service", version="1.0.0")
    app.state.settings = settings or Settings()

    @app.exception_handler(AiProviderError)
    async def handle_ai_error(_: Request, exc: AiProviderError) -> JSONResponse:
        return JSONResponse(status_code=exc.status_code, content={"error": "AI_PROVIDER_ERROR", "detail": str(exc)})

    @app.exception_handler(ShopToolError)
    async def handle_tool_error(_: Request, exc: ShopToolError) -> JSONResponse:
        return JSONResponse(status_code=exc.status_code, content={"error": "SHOP_TOOL_ERROR", "detail": str(exc)})

    app.include_router(health_router.router)
    app.include_router(triage_router.router)
    app.include_router(insights_router.router)
    app.include_router(stylist_router.router)
    return app


app = create_app()
