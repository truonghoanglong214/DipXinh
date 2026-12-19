"""Integration tests for FastAPI presentation layer, Gemini adapter, and Spring Boot tool adapter."""

from __future__ import annotations

import base64
import json

import httpx
import pytest
import respx
from fastapi.testclient import TestClient

from app.domain.exceptions import AiProviderError
from app.domain.models import ImageAttachment
from app.infrastructure.config.settings import Settings
from app.infrastructure.llm.gemini_llm_adapter import GeminiLlmAdapter
from app.infrastructure.tools.http_shop_tools_adapter import HttpShopToolsAdapter
from app.presentation.main import create_app

INTERNAL_KEY = "test-ai-service-key"


def _make_settings(**overrides) -> Settings:
    defaults = {
        "ai_internal_service_key": INTERNAL_KEY,
        "backend_base_url": "http://backend.local:8080",
        "gemini_api_key": "fake-gemini-key",
        "gemini_model": "gemini-2.5-flash",
        "gemini_base_url": "https://generativelanguage.googleapis.com/v1beta",
        "ai_timeout_seconds": 5.0,
    }
    defaults.update(overrides)
    return Settings(**defaults)


def test_health_is_public_and_internal_endpoints_require_service_key() -> None:
    app = create_app(_make_settings())
    client = TestClient(app)

    health = client.get("/health")
    assert health.status_code == 200
    assert health.json()["status"] == "ok"
    assert health.json()["configured"] is True

    unauthorized = client.post(
        "/internal/v1/insights/shop",
        json={"shopName": "Atelier", "fromDate": "2026-12-01", "toDate": "2026-12-19", "analytics": {}},
    )
    assert unauthorized.status_code == 401

    wrong_key = client.post(
        "/internal/v1/insights/shop",
        headers={"X-Internal-Service-Key": "wrong"},
        json={"shopName": "Atelier", "fromDate": "2026-12-01", "toDate": "2026-12-19", "analytics": {}},
    )
    assert wrong_key.status_code == 401


@respx.mock
async def test_gemini_adapter_sends_multimodal_inline_data_and_maps_429() -> None:
    settings = _make_settings()
    adapter = GeminiLlmAdapter(settings)

    endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    route = respx.post(endpoint).mock(
        return_value=httpx.Response(
            200,
            json={
                "candidates": [
                    {
                        "content": {
                            "parts": [{"text": '```json\n{"suggestedPriority":"HIGH","suggestedCategory":"BUG_SYSTEM","summary":"Lỗi","suspectedRootCause":"API","draftReply":"OK","confidence":0.8}\n```'}]
                        }
                    }
                ]
            },
        )
    )

    img_b64 = base64.b64encode(b"fake-png-bytes").decode("ascii")
    resp = await adapter.generate_json(
        system_prompt="System prompt",
        user_text="Mô tả lỗi",
        images=[ImageAttachment(mime_type="image/png", data_base64=img_b64)],
    )
    assert "suggestedPriority" in resp.text
    sent_payload = json.loads(route.calls.last.request.content)
    parts = sent_payload["contents"][0]["parts"]
    assert parts[1]["inlineData"]["mimeType"] == "image/png"
    assert parts[1]["inlineData"]["data"] == img_b64

    respx.post(endpoint).mock(return_value=httpx.Response(429, json={"error": {"message": "Quota exceeded"}}))
    with pytest.raises(AiProviderError) as exc_info:
        await adapter.generate_json("sys", "text", [])
    assert exc_info.value.status_code == 429


@respx.mock
async def test_http_shop_tools_adapter_scopes_url_by_shop_id_and_sends_key() -> None:
    settings = _make_settings()
    adapter = HttpShopToolsAdapter(settings)

    route = respx.post("http://backend.local:8080/v1/internal/ai/shops/shop-xyz/catalog/search").mock(
        return_value=httpx.Response(200, json=[{"productId": "p1", "title": "Váy Lụa"}])
    )
    items = await adapter.search_catalog("shop-xyz", {"query": "vay lua", "mode": "RENT"})
    assert len(items) == 1
    assert route.calls.last.request.headers["X-Internal-Service-Key"] == INTERNAL_KEY


@respx.mock
def test_triage_endpoint_end_to_end_with_mocked_gemini() -> None:
    endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    respx.post(endpoint).mock(
        return_value=httpx.Response(
            200,
            json={
                "candidates": [
                    {
                        "content": {
                            "parts": [
                                {
                                    "text": json.dumps(
                                        {
                                            "suggestedPriority": "URGENT",
                                            "suggestedCategory": "ORDER_PAYMENT",
                                            "summary": "Khách đã chuyển khoản nhưng đơn chưa đổi trạng thái",
                                            "suspectedRootCause": "Chưa xác nhận sao kê",
                                            "draftReply": "Chào shop, đội kỹ thuật đang kiểm tra giao dịch ngay ạ.",
                                            "confidence": 0.91,
                                        }
                                    )
                                }
                            ]
                        }
                    }
                ]
            },
        )
    )

    app = create_app(_make_settings())
    client = TestClient(app)
    resp = client.post(
        "/internal/v1/triage/ticket",
        headers={"X-Internal-Service-Key": INTERNAL_KEY},
        json={
            "ticketCode": "TK-2026-0001",
            "shopName": "Atelier Lụa",
            "category": "ORDER_PAYMENT",
            "priority": "HIGH",
            "subject": "Đơn báo lỗi thanh toán",
            "description": "Khách CK 30% rồi nhưng hệ thống không cập nhật",
            "diagnostics": {"failedOutbox24h": 0},
            "images": [],
        },
    )
    assert resp.status_code == 200, resp.text
    data = resp.json()
    assert data["suggestedPriority"] == "URGENT"
    assert data["confidence"] == 0.91
    assert data["model"] == "gemini-2.5-flash"
