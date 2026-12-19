"""Outbound port for LLM provider (implemented by infrastructure adapters)."""

from __future__ import annotations

from typing import Any, Protocol

from app.domain.models import ImageAttachment, LlmResponse


class LlmProviderPort(Protocol):
    @property
    def model_name(self) -> str: ...

    async def generate_json(
        self,
        system_prompt: str,
        user_text: str,
        images: list[ImageAttachment],
    ) -> LlmResponse: ...

    async def generate_with_tools(
        self,
        system_prompt: str,
        messages: list[dict[str, Any]],
        tool_declarations: list[dict[str, Any]],
    ) -> LlmResponse: ...
