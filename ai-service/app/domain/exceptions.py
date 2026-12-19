"""Domain exceptions (stdlib only)."""

from __future__ import annotations


class AiDomainError(Exception):
    """Base error for AI service domain."""


class AiProviderError(AiDomainError):
    """Raised when the upstream LLM provider fails or returns invalid data."""

    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code


class AiNotConfiguredError(AiProviderError):
    """Raised when Gemini API key is missing."""

    def __init__(self, message: str = "GEMINI_API_KEY is not configured") -> None:
        super().__init__(message, status_code=503)


class ShopToolError(AiDomainError):
    """Raised when calling Spring Boot internal read-only tool APIs fails."""

    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code
