import React from 'react';
import { Eye, ShieldAlert, ShieldCheck, Store, User } from 'lucide-react';
import type { PlatformShopDto } from '@/domains/reporting';
import { Badge, Button, Drawer } from '@/shared/ui';
import { formatDateVi } from '@/shared/utils';

export interface OwnerGroupSummary {
  ownerUserId: string;
  ownerDisplayName: string;
  ownerEmail: string;
  shops: PlatformShopDto[];
  activeCount: number;
  suspendedCount: number;
  totalProductsUsed: number;
  totalStaffUsed: number;
  plans: string[];
  latestCreatedAt: string;
}

export interface PlatformOwnerDetailDrawerProps {
  owner: OwnerGroupSummary | null;
  onClose: () => void;
  onInspectShop: (shopId: string) => void;
  onToggleShopStatus: (shop: PlatformShopDto, nextStatus: 'ACTIVE' | 'SUSPENDED') => void;
}

export const PlatformOwnerDetailDrawer: React.FC<PlatformOwnerDetailDrawerProps> = ({
  owner,
  onClose,
  onInspectShop,
  onToggleShopStatus,
}) => {
  return (
    <Drawer
      isOpen={Boolean(owner)}
      onClose={onClose}
      size="lg"
      title={owner ? owner.ownerDisplayName : 'Chủ sở hữu'}
      description={owner ? `${owner.ownerEmail} · Quản lý ${owner.shops.length} cửa hàng` : undefined}
      footer={
        <Button variant="outline" size="sm" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      {owner && (
        <div className="space-y-5">
          {/* Owner Summary Strip */}
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 p-3.5 rounded-xl bg-surface-subtle border border-border-default">
            <div>
              <span className="text-[11px] text-ink-muted block">Tổng cửa hàng</span>
              <span className="text-base font-bold font-mono text-ink">{owner.shops.length}</span>
            </div>
            <div>
              <span className="text-[11px] text-ink-muted block">Đang hoạt động</span>
              <span className="text-base font-bold font-mono text-status-success-text">
                {owner.activeCount}
              </span>
            </div>
            <div>
              <span className="text-[11px] text-ink-muted block">Đang đình chỉ</span>
              <span className="text-base font-bold font-mono text-status-danger-text">
                {owner.suspendedCount}
              </span>
            </div>
            <div>
              <span className="text-[11px] text-ink-muted block">Tổng SP · NV</span>
              <span className="text-sm font-bold font-mono text-ink">
                {owner.totalProductsUsed} SP · {owner.totalStaffUsed} NV
              </span>
            </div>
          </div>

          {/* Owned Shops List */}
          <div className="space-y-2.5">
            <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-ink-muted">
              <User className="w-3.5 h-3.5" />
              <span>Danh sách cửa hàng thuộc chủ sở hữu ({owner.shops.length})</span>
            </div>

            <div className="space-y-2.5">
              {owner.shops.map((s) => {
                const isSuspended = s.status === 'SUSPENDED';
                return (
                  <div
                    key={s.id}
                    className="p-3.5 rounded-xl border border-border-default bg-surface flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                  >
                    <div className="space-y-1 min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <Store className="w-3.5 h-3.5 text-primary shrink-0" />
                        <span className="text-sm font-semibold text-ink truncate">{s.name}</span>
                        <Badge tone={isSuspended ? 'danger' : 'success'} size="sm" withDot>
                          {isSuspended ? 'SUSPENDED' : 'ACTIVE'}
                        </Badge>
                        <Badge tone="neutral" size="sm">
                          {s.planCode}
                        </Badge>
                      </div>
                      <p className="font-mono text-[11px] text-ink-muted">
                        /shop/{s.slug} · SP {s.productUsed}/{s.productLimit} · NV {s.staffUsed}/{s.staffLimit} · Tạo {formatDateVi(s.createdAt)}
                      </p>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5 shrink-0">
                      <Button
                        variant="ghost"
                        size="sm"
                        leftIcon={<Eye className="w-3.5 h-3.5" />}
                        onClick={() => onInspectShop(s.id)}
                      >
                        Chi tiết
                      </Button>
                      {isSuspended ? (
                        <Button
                          variant="outline"
                          size="sm"
                          leftIcon={<ShieldCheck className="w-3.5 h-3.5" />}
                          onClick={() => onToggleShopStatus(s, 'ACTIVE')}
                        >
                          Kích hoạt lại
                        </Button>
                      ) : (
                        <Button
                          variant="destructive"
                          size="sm"
                          leftIcon={<ShieldAlert className="w-3.5 h-3.5" />}
                          onClick={() => onToggleShopStatus(s, 'SUSPENDED')}
                        >
                          Đình chỉ
                        </Button>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}
    </Drawer>
  );
};
