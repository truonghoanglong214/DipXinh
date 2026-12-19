"""Environment-driven settings using pydantic-settings."""

from __future__ import annotations

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    ai_internal_service_key: str = "dev-internal-ai-key-change-me"
    backend_base_url: str = "http://localhost:8080"
    gemini_api_key: str = ""
    gemini_model: str = "gemini-2.5-flash"
    gemini_base_url: str = "https://generativelanguage.googleapis.com/v1beta"
    ai_timeout_seconds: float = 15.0
    log_level: str = "INFO"

    @property
    def is_configured(self) -> bool:
        return bool(self.gemini_api_key and self.gemini_api_key.strip())
