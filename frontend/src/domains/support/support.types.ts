export type TicketCategory =
  | 'BUG_SYSTEM'
  | 'BILLING_SAAS'
  | 'ORDER_PAYMENT'
  | 'ACCOUNT_ACCESS'
  | 'FEATURE_REQUEST'
  | 'OTHER';

export type TicketPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';

export type TicketStatus = 'OPEN' | 'IN_PROGRESS' | 'WAITING_SHOP' | 'RESOLVED' | 'CLOSED';

export type AiTriageStatus = 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED' | 'SKIPPED';

export interface AiTriageResultDto {
  suggestedPriority: TicketPriority;
  suggestedCategory: TicketCategory;
  summary: string;
  suspectedRootCause: string;
  draftReply: string;
  confidence: number;
  model: string;
}

export interface SupportTicketMessageDto {
  id: string;
  ticketId: string;
  senderUserId: string;
  senderRole: 'SHOP_MEMBER' | 'PLATFORM_ADMIN';
  body: string;
  attachments: string[];
  isInternalNote: boolean;
  createdAt: string;
}

export interface SupportTicketSummaryDto {
  id: string;
  ticketCode: string;
  shopId: string;
  shopName: string | null;
  shopSlug: string | null;
  category: TicketCategory;
  priority: TicketPriority;
  status: TicketStatus;
  subject: string;
  aiTriageStatus: AiTriageStatus;
  aiTriageResult: AiTriageResultDto | null;
  createdAt: string;
  updatedAt: string;
}

export interface SupportTicketDetailDto extends SupportTicketSummaryDto {
  description: string;
  pageUrl: string | null;
  attachments: string[];
  aiTriageAttempts: number;
  resolvedAt: string | null;
  closedAt: string | null;
  messages: SupportTicketMessageDto[];
}

export interface CreateSupportTicketInput {
  category: TicketCategory;
  priority: TicketPriority;
  subject: string;
  description: string;
  pageUrl?: string;
  attachments?: string[];
}

export interface UploadedSupportMediaDto {
  url: string;
  contentType: string;
  size: number;
}

export interface ShopAiInsightsDto {
  headline: string;
  highlights: string[];
  risks: string[];
  recommendedActions: string[];
  model: string;
}

export const TICKET_CATEGORY_LABELS: Record<TicketCategory, string> = {
  BUG_SYSTEM: 'Lỗi hệ thống',
  BILLING_SAAS: 'Gói SaaS & Thanh toán',
  ORDER_PAYMENT: 'Sự cố đơn hàng / cọc',
  ACCOUNT_ACCESS: 'Tài khoản & Khóa shop',
  FEATURE_REQUEST: 'Đề xuất tính năng',
  OTHER: 'Khác',
};

export const TICKET_PRIORITY_LABELS: Record<TicketPriority, string> = {
  LOW: 'Thấp',
  MEDIUM: 'Trung bình',
  HIGH: 'Cao',
  URGENT: 'Khẩn cấp',
};

export const TICKET_STATUS_LABELS: Record<TicketStatus, string> = {
  OPEN: 'Mới mở',
  IN_PROGRESS: 'Đang xử lý',
  WAITING_SHOP: 'Chờ shop phản hồi',
  RESOLVED: 'Đã giải quyết',
  CLOSED: 'Đã đóng',
};

export function ticketStatusTone(
  status: TicketStatus
): 'primary' | 'success' | 'warning' | 'danger' | 'info' | 'neutral' {
  switch (status) {
    case 'OPEN':
      return 'warning';
    case 'IN_PROGRESS':
      return 'info';
    case 'WAITING_SHOP':
      return 'primary';
    case 'RESOLVED':
      return 'success';
    case 'CLOSED':
    default:
      return 'neutral';
  }
}

export function ticketPriorityTone(
  priority: TicketPriority
): 'primary' | 'success' | 'warning' | 'danger' | 'info' | 'neutral' {
  switch (priority) {
    case 'URGENT':
      return 'danger';
    case 'HIGH':
      return 'warning';
    case 'MEDIUM':
      return 'info';
    case 'LOW':
    default:
      return 'neutral';
  }
}

// --- Storefront Chat & AI Stylist Types ---

export type ChatAiMode = 'AI_ACTIVE' | 'HUMAN_HANDOFF' | 'AI_DISABLED';
export type ChatSenderType = 'CUSTOMER' | 'SHOP_STAFF' | 'AI_STYLIST' | 'SYSTEM';
export type ChatConversationStatus = 'OPEN' | 'RESOLVED';

export interface StylistProductCardDto {
  productId: string;
  variantId: string | null;
  title: string;
  imageUrl: string | null;
  sizeLabel: string | null;
  colorLabel: string | null;
  priceLabel: string | null;
  availabilityLabel: string | null;
  reason: string | null;
}

export interface ChatConversationDto {
  id: string;
  shopId: string;
  customerUserId: string | null;
  customerProfileId: string | null;
  guestName: string | null;
  guestPhone: string | null;
  status: ChatConversationStatus;
  aiMode: ChatAiMode;
  aiSummary: string | null;
  aiTurnsUsed: number;
  lastMessagePreview: string | null;
  lastMessageAt: string;
  unreadForShop: number;
  unreadForCustomer: number;
  createdAt: string;
  updatedAt: string;
}

export interface StartConversationResponseDto {
  conversation: ChatConversationDto;
  visitorToken: string | null;
}

export interface ChatMessageDto {
  id: string;
  conversationId: string;
  shopId: string;
  senderType: ChatSenderType;
  senderUserId: string | null;
  body: string;
  attachments: string[];
  structuredCards: StylistProductCardDto[];
  metadata: Record<string, unknown>;
  createdAt: string;
}

export interface StylistCopilotDto {
  conversationSummary: string;
  suggestedReplies: string[];
}
