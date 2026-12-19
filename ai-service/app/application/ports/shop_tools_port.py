"""Outbound port for read-only shop tool calls against Spring Boot internal APIs."""

from __future__ import annotations

from typing import Any, Protocol


class ShopToolsPort(Protocol):
    async def get_context(self, shop_id: str) -> dict[str, Any]: ...

    async def search_catalog(self, shop_id: str, params: dict[str, Any]) -> list[dict[str, Any]]: ...

    async def check_availability(self, shop_id: str, params: dict[str, Any]) -> list[dict[str, Any]]: ...

    async def get_fitting_slots(self, shop_id: str, date: str | None = None) -> dict[str, Any]: ...

    async def lookup_order(self, shop_id: str, order_code: str, phone: str) -> dict[str, Any]: ...
