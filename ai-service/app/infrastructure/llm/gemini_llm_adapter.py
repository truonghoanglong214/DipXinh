"""Google Gemini REST API adapter implementing LlmProviderPort."""

from __future__ import annotations

from typing import Any

import httpx

from app.domain.exceptions import AiNotConfiguredError, AiProviderError
from app.domain.models import ImageAttachment, LlmResponse, LlmToolCall
from app.infrastructure.config.settings import Settings


class GeminiLlmAdapter:
    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    @property
    def model_name(self) -> str:
        return self._settings.gemini_model

    async def generate_json(
        self,
        system_prompt: str,
        user_text: str,
        images: list[ImageAttachment],
    ) -> LlmResponse:
        parts: list[dict[str, Any]] = [{"text": user_text}]
        for img in images[:2]:
            if img.data_base64 and img.mime_type:
                parts.append(
                    {
                        "inlineData": {
                            "mimeType": img.mime_type,
                            "data": img.data_base64,
                        }
                    }
                )
        body: dict[str, Any] = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": [{"role": "user", "parts": parts}],
            "generationConfig": {
                "temperature": 0.25,
                "responseMimeType": "application/json",
            },
        }
        data = await self._call_generate_content(body)
        return self._parse_response(data)

    async def generate_with_tools(
        self,
        system_prompt: str,
        messages: list[dict[str, Any]],
        tool_declarations: list[dict[str, Any]],
    ) -> LlmResponse:
        body: dict[str, Any] = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": messages,
            "generationConfig": {
                "temperature": 0.35,
            },
        }
        if tool_declarations:
            body["tools"] = [{"functionDeclarations": tool_declarations}]
        else:
            body["generationConfig"]["responseMimeType"] = "application/json"
        data = await self._call_generate_content(body)
        return self._parse_response(data)

    async def _call_generate_content(self, body: dict[str, Any]) -> dict[str, Any]:
        if not self._settings.is_configured:
            raise AiNotConfiguredError()

        base = self._settings.gemini_base_url.rstrip("/")
        url = f"{base}/models/{self._settings.gemini_model}:generateContent"
        try:
            async with httpx.AsyncClient(timeout=self._settings.ai_timeout_seconds) as client:
                resp = await client.post(
                    url,
                    params={"key": self._settings.gemini_api_key.strip()},
                    json=body,
                )
        except httpx.TimeoutException as exc:
            raise AiProviderError("Gemini API timed out", status_code=504) from exc
        except httpx.HTTPError as exc:
            raise AiProviderError(f"Gemini API network error: {exc}", status_code=502) from exc

        if resp.status_code == 429:
            raise AiProviderError("Gemini API quota/rate limit exceeded", status_code=429)
        if resp.status_code >= 400:
            raise AiProviderError(f"Gemini API error HTTP {resp.status_code}", status_code=resp.status_code)

        return resp.json()

    def _parse_response(self, data: dict[str, Any]) -> LlmResponse:
        candidates = data.get("candidates") or []
        if not candidates:
            return LlmResponse(text="")
        content = candidates[0].get("content") or {}
        parts = content.get("parts") or []
        texts: list[str] = []
        tool_calls: list[LlmToolCall] = []
        for part in parts:
            if not isinstance(part, dict):
                continue
            if "text" in part and part["text"]:
                texts.append(str(part["text"]))
            if "functionCall" in part and isinstance(part["functionCall"], dict):
                fc = part["functionCall"]
                name = str(fc.get("name") or "").strip()
                if name:
                    args = fc.get("args") if isinstance(fc.get("args"), dict) else {}
                    tool_calls.append(LlmToolCall(name=name, args=args))
        return LlmResponse(text="\n".join(texts).strip(), tool_calls=tool_calls)
