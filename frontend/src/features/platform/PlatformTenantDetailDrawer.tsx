import { useCallback, useEffect, useState } from 'react';
import { CalendarPlus, ShieldAlert, ShieldCheck, Sparkles, Store } from 'lucide-react';
import {
  reportingApi,
  type PlatformPlanDto,
  type PlatformShopAnalyticsDto,
  type PlatformShopDto,
} from '@/domains/reporting';
import { AuditConfirmDialog, type AuditConfirmPayload } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  Drawer,
  LoadingState,
  Select,
  useToast,
} from '@/shared/ui';
import { QuotaBar } from '@/shared/ui/charts';
import { formatDateVi, formatVnd } from '@/shared/utils';

export interface PlatformTenantDetailDrawerProps {
  shopId: string | null;
  fromDate?: string;
  toDate?: string;
  onClose: () => void;
  onUpdated?: () => void;
}

export function PlatformTenantDetailDrawer({
  shopId,
  fromDate,
  toDate,
  onClose,
  onUpdated,
}: PlatformTenantDetailDrawerProps) {
  const { toast } = useToast();
  const [detail, setDetail] = useState<PlatformShopAnalyticsDto | null>(null);
  const [shopMeta, setShopMeta] = useState<PlatformShopDto | null>(null);
  const [plans, setPlans] = useState<PlatformPlanDto[]>([]);
  const [selectedPlan, setSelectedPlan] = useState('');
  const [extendMonths, setExtendMonths] = useState<number>(1);
  const [isLoading, setIsLoading] = useState(false);
  const [isMutating, setIsMutating] = useState(false);

  const [confirmAction, setConfirmAction] = useState<
    | { type: 'plan'; planCode: string }
    | { type: 'extend'; addMonths: number }
    | { type: 'status'; nextStatus: 'ACTIVE' | 'SUSPENDED' }
    | null
  >(null);

  const loadData = useCallback(async () => {
    if (!shopId) return;
    setIsLoading(true);
    try {
      const [shopRes, plansRes, shopsRes] = await Promise.all([
        reportingApi.getPlatformShopAnalytics(shopId, { from: fromDate, to: toDate }),
        reportingApi.listPlatformPlans(),
        reportingApi.listPlatformShops(),
      ]);
      setDetail(shopRes);
      setPlans(plansRes);
      setSelectedPlan(shopRes.planCode);
      setShopMeta(shopsRes.find((s) => s.id === shopId) ?? null);
    } catch (err) {
      toast.error('Không thể tải chi tiết cửa hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [fromDate, shopId, toDate, toast]);

  useEffect(() => {
    if (shopId) {
      loadData();
    } else {
      setDetail(null);
    }
  }, [loadData, shopId]);

  const handleConfirm = async (payload: AuditConfirmPayload) => {
    const reason = payload.reason;
    if (!detail || !confirmAction) return;
    setIsMutating(true);
    try {
      if (confirmAction.type === 'plan') {
        const updatedShop = await reportingApi.updatePlatformShopPlan(detail.shopId, confirmAction.planCode, reason);
        toast.success(`Đã chuyển ${detail.name} sang gói ${confirmAction.planCode}`);
        if (updatedShop?.quotaWarnings && updatedShop.quotaWarnings.length > 0) {
          toast.warning('Shop hiện đang vượt hạn mức gói mới', {
            description: updatedShop.quotaWarnings.join(' '),
          });
        }
      } else if (confirmAction.type === 'extend') {
        await reportingApi.extendPlatformShopSubscription(detail.shopId, {
          addMonths: confirmAction.addMonths,
          status: 'ACTIVE',
          reason,
        });
        toast.success(`Đã gia hạn thêm ${confirmAction.addMonths} tháng cho ${detail.name}`);
      } else {
        await reportingApi.updatePlatformShopStatus(detail.shopId, confirmAction.nextStatus, reason);
        toast.success(
          confirmAction.nextStatus === 'SUSPENDED'
            ? `Đã đình chỉ ${detail.name}`
            : `Đã kích hoạt lại ${detail.name}`
        );
      }
      setConfirmAction(null);
      await loadData();
      onUpdated?.();
    } catch (err) {
      toast.error('Thao tác thất bại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsMutating(false);
    }
  };

  return (
    <>
      <Drawer
        isOpen={Boolean(shopId)}
        onClose={onClose}
        size="lg"
        title={detail ? detail.name : 'Chi tiết cửa hàng'}
        description={detail ? `/shop/${detail.slug} · Chủ shop: ${detail.ownerEmail}` : undefined}
      >
        {isLoading || !detail ? (
          <LoadingState message="Đang tải dữ liệu tổng hợp của cửa hàng..." />
        ) : (
          <div className="space-y-5">
            {/* Identity & Status */}
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-border-default bg-surface-subtle/60 p-3.5">
              <div className="flex items-center gap-2.5">
                <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-primary-soft text-primary">
                  <Store className="h-4 w-4" aria-hidden="true" />
                </div>
                <div>
                  <p className="text-xs font-semibold text-ink">{detail.ownerDisplayName}</p>
                  <p className="font-mono text-[11px] text-ink-muted">
                    Tham gia: {formatDateVi(detail.createdAt)}
                  </p>
                </div>
              </div>
              <div className="flex items-center gap-2">
                <Badge tone="neutral">{detail.planCode}</Badge>
                <Badge tone={detail.status === 'SUSPENDED' ? 'danger' : 'success'} withDot>
                  {detail.status}
                </Badge>
              </div>
            </div>

            {/* Non-PII Financial Metrics */}
            <div className="grid grid-cols-2 gap-3">
              <Card className="border-border-default bg-surface">
                <CardContent className="p-3.5">
                  <p className="text-[11px] uppercase tracking-wide text-ink-subtle">Tổng GMV</p>
                  <p className="mt-1 font-mono text-lg font-semibold tabular-nums text-ink">
                    {formatVnd(detail.totalGmv)}
                  </p>
                  <p className="mt-0.5 text-[11px] text-ink-muted">
                    Thuê {formatVnd(detail.rentalGmv)} · Bán {formatVnd(detail.saleGmv)}
                  </p>
                </CardContent>
              </Card>

              <Card className="border-border-default bg-surface">
                <CardContent className="p-3.5">
                  <p className="text-[11px] uppercase tracking-wide text-ink-subtle">
                    Quỹ cọc & Đơn hàng
                  </p>
                  <p className="mt-1 font-mono text-lg font-semibold tabular-nums text-status-warning-text">
                    {formatVnd(detail.heldDeposits)}
                  </p>
                  <p className="mt-0.5 text-[11px] text-ink-muted">
                    {detail.rentalOrdersCount} thuê · {detail.saleOrdersCount} bán · {detail.activeCustomersCount} khách
                  </p>
                </CardContent>
              </Card>
            </div>

            {/* Quota Bars */}
            <Card className="border-border-default bg-surface">
              <CardContent className="space-y-3 p-4">
                <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-subtle">
                  Mức sử dụng hạn mức gói ({detail.planCode})
                </h3>
                <QuotaBar
                  label="Sản phẩm (Catalog)"
                  used={detail.productUsed}
                  limit={detail.productLimit}
                  unit="SP"
                />
                <QuotaBar
                  label="Nhân sự hoạt động"
                  used={detail.staffUsed}
                  limit={detail.staffLimit}
                  unit="NV"
                />
              </CardContent>
            </Card>

            {/* SaaS Plan Switcher */}
            <Card className="border-border-default bg-surface">
              <CardContent className="space-y-3 p-4">
                <div className="flex items-center gap-2">
                  <Sparkles className="h-4 w-4 text-primary" aria-hidden="true" />
                  <h3 className="text-sm font-semibold text-ink">Chuyển gói SaaS</h3>
                </div>
                <div className="flex flex-col gap-2 sm:flex-row">
                  <Select
                    value={selectedPlan}
                    onChange={(e) => setSelectedPlan(e.target.value)}
                    aria-label="Chọn gói SaaS"
                    className="flex-1"
                  >
                    {plans.map((p) => (
                      <option key={p.id} value={p.code}>
                        {p.name} ({p.code}) — {p.productLimit} SP · {p.staffLimit} NV
                      </option>
                    ))}
                  </Select>
                  <Button
                    variant="primary"
                    size="sm"
                    disabled={!selectedPlan || selectedPlan === detail.planCode}
                    onClick={() => setConfirmAction({ type: 'plan', planCode: selectedPlan })}
                  >
                    Áp dụng gói
                  </Button>
                </div>
              </CardContent>
            </Card>

            {/* Subscription Extension */}
            <Card className="border-border-default bg-surface">
              <CardContent className="space-y-3 p-4">
                <div className="flex items-center justify-between gap-2 flex-wrap">
                  <div className="flex items-center gap-2">
                    <CalendarPlus className="h-4 w-4 text-primary" aria-hidden="true" />
                    <h3 className="text-sm font-semibold text-ink">Thời hạn gói (Subscription)</h3>
                  </div>
                  {shopMeta?.subscriptionEndsAt && (
                    <Badge tone="info" size="sm">
                      {shopMeta.subscriptionStatus || 'ACTIVE'} · Hết hạn{' '}
                      {formatDateVi(shopMeta.subscriptionEndsAt)}
                    </Badge>
                  )}
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {[1, 3, 6, 12].map((m) => (
                    <Button
                      key={m}
                      size="sm"
                      variant={extendMonths === m ? 'secondary' : 'outline'}
                      onClick={() => setExtendMonths(m)}
                    >
                      +{m} tháng
                    </Button>
                  ))}
                  <Button
                    variant="primary"
                    size="sm"
                    className="ml-auto"
                    onClick={() => setConfirmAction({ type: 'extend', addMonths: extendMonths })}
                  >
                    Gia hạn +{extendMonths} tháng
                  </Button>
                </div>
              </CardContent>
            </Card>

            {/* Suspend / Reactivate */}
            <div className="flex items-center justify-between rounded-xl border border-border-default bg-surface-subtle/50 p-4">
              <div>
                <p className="text-xs font-semibold text-ink">Trạng thái vận hành Tenant</p>
                <p className="text-[11px] text-ink-muted">
                  Mọi thay đổi gói và trạng thái đều được ghi vào Nhật ký Kiểm toán.
                </p>
              </div>
              {detail.status === 'SUSPENDED' ? (
                <Button
                  variant="outline"
                  size="sm"
                  leftIcon={<ShieldCheck className="h-3.5 w-3.5" />}
                  onClick={() => setConfirmAction({ type: 'status', nextStatus: 'ACTIVE' })}
                >
                  Kích hoạt lại
                </Button>
              ) : (
                <Button
                  variant="destructive"
                  size="sm"
                  leftIcon={<ShieldAlert className="h-3.5 w-3.5" />}
                  onClick={() => setConfirmAction({ type: 'status', nextStatus: 'SUSPENDED' })}
                >
                  Đình chỉ shop
                </Button>
              )}
            </div>
          </div>
        )}
      </Drawer>

      <AuditConfirmDialog
        isOpen={Boolean(confirmAction)}
        onClose={() => setConfirmAction(null)}
        onConfirm={handleConfirm}
        isLoading={isMutating}
        variant={
          confirmAction?.type === 'status' && confirmAction.nextStatus === 'SUSPENDED'
            ? 'danger'
            : 'warning'
        }
        title={
          confirmAction?.type === 'plan'
            ? `Chuyển ${detail?.name} sang gói ${confirmAction.planCode}?`
            : confirmAction?.type === 'extend'
              ? `Gia hạn thêm ${confirmAction.addMonths} tháng cho ${detail?.name}?`
              : confirmAction?.nextStatus === 'SUSPENDED'
                ? `Đình chỉ cửa hàng ${detail?.name}?`
                : `Kích hoạt lại cửa hàng ${detail?.name}?`
        }
        description={
          confirmAction?.type === 'plan'
            ? 'Hạn mức sản phẩm và nhân sự của cửa hàng sẽ được cập nhật ngay lập tức.'
            : confirmAction?.type === 'extend'
              ? 'Ngày hết hạn gói SaaS sẽ được cộng thêm và trạng thái chuyển sang ACTIVE.'
              : 'Thay đổi sẽ có hiệu lực ngay lập tức và được lưu vào Nhật ký Kiểm toán.'
        }
        confirmLabel="Xác nhận"
      />
    </>
  );
}
