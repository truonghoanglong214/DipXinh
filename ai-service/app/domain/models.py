"""Pure Python domain models (zero FastAPI / httpx / Pydantic imports)."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any


@dataclass(frozen=True)
class ImageAttachment:
    mime_type: str
    data_base64: str


@dataclass(frozen=True)
class LlmToolCall:
    name: str
    args: dict[str, Any]


@dataclass(frozen=True)
class LlmResponse:
    text: str
    tool_calls: list[LlmToolCall] = field(default_factory=list)


@dataclass(frozen=True)
class TriageTicketInput:
    ticket_code: str
    shop_name: str
    category: str
    priority: str
    subject: str
    description: str
    page_url: str | None = None
    diagnostics: dict[str, Any] = field(default_factory=dict)
    images: list[ImageAttachment] = field(default_factory=list)


@dataclass(frozen=True)
class TriageTicketOutput:
    suggested_priority: str
    suggested_category: str
    summary: str
    suspected_root_cause: str
    draft_reply: str
    confidence: float
    model: str


@dataclass(frozen=True)
class ShopInsightsInput:
    shop_name: str
    from_date: str
    to_date: str
    analytics: dict[str, Any]


@dataclass(frozen=True)
class ShopInsightsOutput:
    headline: str
    highlights: list[str]
    risks: list[str]
    recommended_actions: list[str]
    model: str


@dataclass(frozen=True)
class ChatTurn:
    sender_type: str
    body: str


@dataclass(frozen=True)
class StylistCard:
    product_id: str
    variant_id: str | None = None
    title: str = ""
    image_url: str | None = None
    size_label: str | None = None
    color_label: str | None = None
    price_label: str | None = None
    availability_label: str | None = None
    reason: str | None = None


@dataclass(frozen=True)
class StylistRequest:
    shop_id: str
    shop_name: str
    shop_persona: str | None
    history: list[ChatTurn]
    images: list[ImageAttachment] = field(default_factory=list)
    current_date_iso: str | None = None


@dataclass(frozen=True)
class StylistReplyOutput:
    reply_text: str
    cards: list[StylistCard]
    handoff_suggested: bool
    conversation_summary: str
    tools_called: list[str]
    model: str


@dataclass(frozen=True)
class StylistCopilotOutput:
    conversation_summary: str
    suggested_replies: list[str]
