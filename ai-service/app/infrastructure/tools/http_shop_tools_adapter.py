"""HTTP adapter invoking Spring Boot read-only Internal AI Tool APIs."""

from __future__ import annotations

from typing import Any

import httpx

from app.domain.exceptions import ShopToolError
from app.infrastructure.config.settings import Settings


class HttpShopToolsAdapter:
    def __init__(self, settings: Settings) -> None:
        self._base_url = settings.backend_base_url.rstrip("/")
        self._internal_key = settings.ai_internal_service_key.strip()
        self._timeout = min(10.0, settings.ai_timeout_seconds)

    def _headers(self) -> dict[str, str]:
        return {
            "X-Internal-Service-Key": self._internal_key,
            "Accept": "application/json",
            "Content-Type": "application/json",
        }

    async def get_context(self, shop_id: str) -> dict[str, Any]:
        return await self._request("GET", f"/v1/internal/ai/shops/{shop_id}/context")

    async def search_catalog(self, shop_id: str, params: dict[str, Any]) -> list[dict[str, Any]]:
        result = await self._request("POST", f"/v1/internal/ai/shops/{shop_id}/catalog/search", json_body=params)
        return result if isinstance(result, list) else []

    async def check_availability(self, shop_id: str, params: dict[str, Any]) -> list[dict[str, Any]]:
        result = await self._request("POST", f"/v1/internal/ai/shops/{shop_id}/availability/check", json_body=params)
        return result if isinstance(result, list) else []

    async def get_fitting_slots(self, shop_id: str, date: str | None = None) -> dict[str, Any]:
        query = {"date": date} if date else None
        return await self._request("GET", f"/v1/internal/ai/shops/{shop_id}/fitting-slots", params=query)

    async def lookup_order(self, shop_id: str, order_code: str, phone: str) -> dict[str, Any]:
        return await self._request(
            "POST",
            f"/v1/internal/ai/shops/{shop_id}/orders/lookup",
            json_body={"orderCode": order_code, "phone": phone},
        )

    async def _request(
        self,
        method: str,
        path: str,
        json_body: dict[str, Any] | None = None,
        params: dict[str, Any] | None = None,
    ) -> Any:
        url = f"{self._base_url}{path}"
        try:
            async with httpx.AsyncClient(timeout=self._timeout) as client:
                resp = await client.request(
                    method,
                    url,
                    headers=self._headers(),
                    json=json_body,
                    params=params,
                )
        except httpx.HTTPError as exc:
            raise ShopToolError(f"Failed calling backend tool {path}: {exc}", status_code=502) from exc

        if resp.status_code == 404:
            raise ShopToolError("Không tìm thấy dữ liệu phù hợp", status_code=404)
        if resp.status_code >= 400:
            raise ShopToolError(f"Backend tool error HTTP {resp.status_code}", status_code=resp.status_code)
        return resp.json()
