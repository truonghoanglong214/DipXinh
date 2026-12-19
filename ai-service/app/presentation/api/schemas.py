"""FastAPI Pydantic DTOs and domain mappers."""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, Field

from app.domain.models import (
    ChatTurn,
    ImageAttachment,
    ShopInsightsInput,
    StylistCard,
    StylistRequest,
    TriageTicketInput,
)


class ImageAttachmentDto(BaseModel):
    mimeType: str
    dataBase64: str


class TriageTicketRequestDto(BaseModel):
    ticketCode: str
    shopName: str
    category: str
    priority: str
    subject: str
    description: str
    pageUrl: str | None = None
    diagnostics: dict[str, Any] = Field(default_factory=dict)
    images: list[ImageAttachmentDto] = Field(default_factory=list)

    def to_domain(self) -> TriageTicketInput:
        return TriageTicketInput(
            ticket_code=self.ticketCode,
            shop_name=self.shopName,
            category=self.category,
            priority=self.priority,
            subject=self.subject,
            description=self.description,
            page_url=self.pageUrl,
            diagnostics=self.diagnostics,
            images=[ImageAttachment(mime_type=i.mimeType, data_base64=i.dataBase64) for i in self.images],
        )


class TriageTicketResponseDto(BaseModel):
    suggestedPriority: str
    suggestedCategory: str
    summary: str
    suspectedRootCause: str
    draftReply: str
    confidence: float
    model: str


class ShopInsightsRequestDto(BaseModel):
    shopName: str
    fromDate: str
    toDate: str
    analytics: dict[str, Any] = Field(default_factory=dict)

    def to_domain(self) -> ShopInsightsInput:
        return ShopInsightsInput(
            shop_name=self.shopName,
            from_date=self.fromDate,
            to_date=self.toDate,
            analytics=self.analytics,
        )


class ShopInsightsResponseDto(BaseModel):
    headline: str
    highlights: list[str]
    risks: list[str]
    recommendedActions: list[str]
    model: str


class ChatTurnDto(BaseModel):
    senderType: str
    body: str


class StylistCardDto(BaseModel):
    productId: str
    variantId: str | None = None
    title: str = ""
    imageUrl: str | None = None
    sizeLabel: str | None = None
    colorLabel: str | None = None
    priceLabel: str | None = None
    availabilityLabel: str | None = None
    reason: str | None = None

    @classmethod
    def from_domain(cls, card: StylistCard) -> StylistCardDto:
        return cls(
            productId=card.product_id,
            variantId=card.variant_id,
            title=card.title,
            imageUrl=card.image_url,
            sizeLabel=card.size_label,
            colorLabel=card.color_label,
            priceLabel=card.price_label,
            availabilityLabel=card.availability_label,
            reason=card.reason,
        )


class StylistReplyRequestDto(BaseModel):
    shopId: str
    shopName: str
    shopPersona: str | None = None
    currentDateIso: str | None = None
    history: list[ChatTurnDto] = Field(default_factory=list)
    images: list[ImageAttachmentDto] = Field(default_factory=list)

    def to_domain(self) -> StylistRequest:
        return StylistRequest(
            shop_id=self.shopId,
            shop_name=self.shopName,
            shop_persona=self.shopPersona,
            current_date_iso=self.currentDateIso,
            history=[ChatTurn(sender_type=t.senderType, body=t.body) for t in self.history],
            images=[ImageAttachment(mime_type=i.mimeType, data_base64=i.dataBase64) for i in self.images],
        )


class StylistReplyResponseDto(BaseModel):
    replyText: str
    cards: list[StylistCardDto]
    handoffSuggested: bool
    conversationSummary: str
    toolsCalled: list[str]
    model: str


class StylistCopilotRequestDto(BaseModel):
    shopName: str
    shopPersona: str | None = None
    history: list[ChatTurnDto] = Field(default_factory=list)


class StylistCopilotResponseDto(BaseModel):
    conversationSummary: str
    suggestedReplies: list[str]
