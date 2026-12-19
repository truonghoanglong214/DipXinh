import React from 'react';
import { Link } from 'react-router-dom';
import { Calendar, ShoppingBag } from 'lucide-react';
import type { StylistProductCardDto } from '@/domains/support';
import { Badge } from '@/shared/ui';

export interface StylistProductCardProps {
  shopSlug: string;
  card: StylistProductCardDto;
}

export const StylistProductCard: React.FC<StylistProductCardProps> = ({ shopSlug, card }) => {
  const productHref = `/shop/${encodeURIComponent(shopSlug)}/products/${encodeURIComponent(card.productId)}`;
  const fittingHref = card.variantId
    ? `/shop/${encodeURIComponent(shopSlug)}/fitting?variantId=${encodeURIComponent(card.variantId)}`
    : `/shop/${encodeURIComponent(shopSlug)}/fitting`;

  return (
    <div className="rounded-xl border border-border-default bg-surface p-2.5 space-y-2 shadow-card">
      <div className="flex gap-2.5">
        {card.imageUrl ? (
          <img
            src={card.imageUrl}
            alt={card.title}
            className="w-16 h-20 rounded-lg object-cover border border-border-subtle shrink-0"
          />
        ) : (
          <div className="w-16 h-20 rounded-lg bg-surface-subtle border border-border-subtle flex items-center justify-center text-ink-muted shrink-0">
            <ShoppingBag className="w-5 h-5" />
          </div>
        )}
        <div className="min-w-0 flex-1 space-y-1">
          <p className="text-xs font-semibold text-ink line-clamp-2 leading-snug">{card.title}</p>
          <div className="flex flex-wrap items-center gap-1">
            {card.sizeLabel && (
              <Badge tone="neutral" size="sm">
                Size {card.sizeLabel}
              </Badge>
            )}
            {card.colorLabel && (
              <Badge tone="neutral" size="sm">
                {card.colorLabel}
              </Badge>
            )}
          </div>
          {card.priceLabel && (
            <p className="text-[11px] font-semibold font-mono text-primary tabular-nums">
              {card.priceLabel}
            </p>
          )}
          {card.availabilityLabel && (
            <Badge tone="success" size="sm">
              {card.availabilityLabel}
            </Badge>
          )}
        </div>
      </div>

      {card.reason && (
        <p className="text-[11px] text-ink-muted leading-relaxed">{card.reason}</p>
      )}

      <div className="grid grid-cols-2 gap-1.5 pt-1">
        <Link
          to={productHref}
          className="inline-flex items-center justify-center gap-1 px-2 py-1.5 rounded-lg bg-primary text-primary-foreground text-[11px] font-medium hover:opacity-95 transition-opacity"
        >
          Xem & Đặt thuê
        </Link>
        <Link
          to={fittingHref}
          className="inline-flex items-center justify-center gap-1 px-2 py-1.5 rounded-lg border border-border-default bg-surface hover:bg-surface-subtle text-[11px] font-medium text-ink transition-colors"
        >
          <Calendar className="w-3 h-3" />
          Hẹn thử đồ
        </Link>
      </div>
    </div>
  );
};
