import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate, useOutletContext } from 'react-router-dom';
import gsap from 'gsap';
import { useGSAP } from '@gsap/react';
import {
  ArrowRight,
  CalendarClock,
  CheckCircle2,
  Clock,
  Package,
  Plus,
  Sparkles,
  Wallet,
} from 'lucide-react';
import {
  bookingApi,
  fittingApi,
  FITTING_STATUS_META,
  RENTAL_STATUS_META,
  type FittingAppointmentDto,
  type RentalOrderDto,
} from '@/domains/rental';
import type { DomainRole } from '@/domains/auth';
import { reportingApi } from '@/domains/reporting';
import type { Shop } from '@/domains/tenant';
import { PageHeader } from '@/shared/patterns';
import { Badge, Button, Card, CardContent, DataTable, Tabs, type DataTableColumn } from '@/shared/ui';
import { formatDateTimeVi, formatTimeVi, formatVnd, getLocalDateString } from '@/shared/utils';
import { RentalOrderDetailDrawer } from '../orders/RentalOrderDetailDrawer';
import { WalkInPosDrawer } from '../orders/WalkInPosDrawer';

gsap.registerPlugin(useGSAP);

export const TodayDeskPage: React.FC = () => {
  const { shop, currentRole } = useOutletContext<{ shop: Shop; currentRole?: DomainRole }>();
  const navigate = useNavigate();
  const containerRef = useRef<HTMLDivElement>(null);

  const [orders, setOrders] = useState<RentalOrderDto[]>([]);
  const [todayFittings, setTodayFittings] = useState<FittingAppointmentDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [activeTab, setActiveTab] = useState<'pending' | 'handover' | 'return'>('pending');
  const [selectedOrder, setSelectedOrder] = useState<RentalOrderDto | null>(null);
  const [isWalkInOpen, setIsWalkInOpen] = useState(false);
  const [walkInPrefill, setWalkInPrefill] = useState<{
    name?: string;
    phone?: string;
    email?: string;
    variantId?: string;
  } | null>(null);

  const isStaffOnly = currentRole === 'SHOP_STAFF';

  const loadOrders = useCallback(async () => {
    setIsLoading(true);
    try {
      const today = getLocalDateString();
      const [data, fits] = await Promise.all([
        bookingApi.listOrders(shop.id),
        fittingApi.listShopFittings(shop.id, today).catch(() => []),
        reportingApi.getTodayDesk(shop.id).catch(() => null),
      ]);
      setOrders(data);
      setTodayFittings(fits);
    } catch {
      setOrders([]);
    } finally {
      setIsLoading(false);
    }
  }, [shop.id]);

  useEffect(() => {
    loadOrders();
  }, [loadOrders]);

  useGSAP(
    () => {
      if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
      gsap.from('.kpi-card', {
        y: 12,
        opacity: 0,
        duration: 0.35,
        stagger: 0.06,
        ease: 'power2.out',
        clearProps: 'transform,opacity',
      });
    },
    { scope: containerRef }
  );

  const pendingOrders = useMemo(
    () => orders.filter((o) => o.status === 'PENDING_PAYMENT'),
    [orders]
  );
  const confirmedOrders = useMemo(
    () => orders.filter((o) => o.status === 'CONFIRMED'),
    [orders]
  );
  const inProgressOrders = useMemo(
    () => orders.filter((o) => o.status === 'IN_PROGRESS'),
    [orders]
  );
  const completedOrders = useMemo(
    () => orders.filter((o) => o.status === 'COMPLETED'),
    [orders]
  );

  const heldDepositTotal = useMemo(
    () => inProgressOrders.reduce((sum, o) => sum + (o.depositCollected || 0), 0),
    [inProgressOrders]
  );

  const currentTabRows =
    activeTab === 'pending'
      ? pendingOrders
      : activeTab === 'handover'
        ? confirmedOrders
        : inProgressOrders;

  const columns: DataTableColumn<RentalOrderDto>[] = [
    {
      id: 'code',
      header: 'Đơn thuê',
      isMobilePrimary: true,
      cell: (row) => (
        <div>
          <span className="font-mono text-xs font-semibold text-primary block">
            {row.publicCode}
          </span>
          <span className="text-[11px] text-ink-muted">
            {row.customer?.contactName} · {row.customer?.contactPhone || '—'}
          </span>
        </div>
      ),
    },
    {
      id: 'schedule',
      header: 'Lịch nhận / trả',
      cell: (row) => (
        <span className="text-[11px] font-mono text-ink-muted">
          {formatDateTimeVi(row.pickupAt)} → {formatDateTimeVi(row.returnDueAt)}
        </span>
      ),
    },
    {
      id: 'amount',
      header: 'Số tiền',
      align: 'right',
      cell: (row) => (
        <span className="font-mono text-xs font-semibold text-ink tabular-nums">
          {formatVnd(row.rentalAmount)}
        </span>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (row) => {
        const meta = RENTAL_STATUS_META[row.status];
        return (
          <Badge tone={meta.tone} size="sm" withDot>
            {meta.label}
          </Badge>
        );
      },
    },
  ];

  return (
    <div ref={containerRef} className="space-y-6">
      <PageHeader
        title="Bàn làm việc ca trực"
        subtitle={`Tổng quan điều phối đơn thuê, giao nhận và tiền cọc của ${shop.name}.`}
        actions={
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="w-4 h-4" />}
            onClick={() => setIsWalkInOpen(true)}
          >
            Tạo đơn Walk-in
          </Button>
        }
      />

      {/* 4 Action KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <button
          type="button"
          onClick={() => navigate(`/dashboard/${shop.slug}/orders?status=PENDING_PAYMENT`)}
          className="kpi-card text-left p-4 rounded-xl border border-border-default bg-surface hover:border-primary/40 transition-colors cursor-pointer"
        >
          <div className="flex items-center justify-between text-xs text-ink-muted">
            <span>Chờ duyệt cọc 30%</span>
            <Clock className="w-4 h-4 text-status-warning" />
          </div>
          <p className="text-2xl font-bold font-mono tabular-nums text-ink mt-2">
            {pendingOrders.length}
          </p>
          <p className="text-[11px] text-ink-muted mt-1">Đơn cần đối soát chuyển khoản</p>
        </button>

        <button
          type="button"
          onClick={() => navigate(`/dashboard/${shop.slug}/orders?status=CONFIRMED`)}
          className="kpi-card text-left p-4 rounded-xl border border-border-default bg-surface hover:border-primary/40 transition-colors cursor-pointer"
        >
          <div className="flex items-center justify-between text-xs text-ink-muted">
            <span>Sẵn sàng giao đồ</span>
            <CheckCircle2 className="w-4 h-4 text-status-info" />
          </div>
          <p className="text-2xl font-bold font-mono tabular-nums text-ink mt-2">
            {confirmedOrders.length}
          </p>
          <p className="text-[11px] text-ink-muted mt-1">Đã xác nhận cọc giữ chỗ</p>
        </button>

        <button
          type="button"
          onClick={() => navigate(`/dashboard/${shop.slug}/orders?status=IN_PROGRESS`)}
          className="kpi-card text-left p-4 rounded-xl border border-border-default bg-surface hover:border-primary/40 transition-colors cursor-pointer"
        >
          <div className="flex items-center justify-between text-xs text-ink-muted">
            <span>Đang cho thuê</span>
            <Sparkles className="w-4 h-4 text-primary" />
          </div>
          <p className="text-2xl font-bold font-mono tabular-nums text-ink mt-2">
            {inProgressOrders.length}
          </p>
          <p className="text-[11px] text-ink-muted mt-1">Chờ nhận trả & tất toán cọc</p>
        </button>

        <button
          type="button"
          onClick={() =>
            navigate(
              isStaffOnly
                ? `/dashboard/${shop.slug}/orders?status=COMPLETED`
                : `/dashboard/${shop.slug}/finance`
            )
          }
          className="kpi-card text-left p-4 rounded-xl border border-border-default bg-surface hover:border-primary/40 transition-colors cursor-pointer"
        >
          <div className="flex items-center justify-between text-xs text-ink-muted">
            <span>{isStaffOnly ? 'Đơn đã hoàn tất' : 'Tiền cọc đang giữ'}</span>
            <Wallet className="w-4 h-4 text-status-success" />
          </div>
          <p className="text-2xl font-bold font-mono tabular-nums text-ink mt-2">
            {isStaffOnly ? completedOrders.length : formatVnd(heldDepositTotal)}
          </p>
          <p className="text-[11px] text-ink-muted mt-1">
            {isStaffOnly ? 'Đã trả đồ & tất toán xong' : 'Tổng cọc thế chân đang giữ của khách'}
          </p>
        </button>
      </div>

      {/* 8/4 Operational Workspace */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <Card className="lg:col-span-8">
          <CardContent className="p-5 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <Tabs
                activeId={activeTab}
                onChange={(id) => setActiveTab(id as 'pending' | 'handover' | 'return')}
                items={[
                  { id: 'pending', label: 'Chờ duyệt cọc', count: pendingOrders.length },
                  { id: 'handover', label: 'Chờ giao đồ', count: confirmedOrders.length },
                  { id: 'return', label: 'Đang thuê / Chờ trả', count: inProgressOrders.length },
                ]}
              />
              <Button
                variant="ghost"
                size="sm"
                rightIcon={<ArrowRight className="w-3.5 h-3.5" />}
                onClick={() => navigate(`/dashboard/${shop.slug}/orders`)}
              >
                Xem tất cả đơn
              </Button>
            </div>

            <DataTable
              columns={columns}
              data={currentTabRows.slice(0, 8)}
              getRowKey={(r) => r.id}
              isLoading={isLoading}
              onRowClick={(row) => setSelectedOrder(row)}
              emptyTitle="Không có đơn cần xử lý ở mục này"
              emptyDescription="Mọi tác vụ trong nhóm này đã gọn gàng."
            />
          </CardContent>
        </Card>

        <Card className="lg:col-span-4">
          <CardContent className="p-5 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-sm font-semibold text-ink">Lịch hẹn thử đồ hôm nay</h2>
              <Button
                variant="ghost"
                size="sm"
                onClick={() => navigate(`/dashboard/${shop.slug}/schedule?tab=fittings`)}
              >
                Tất cả
              </Button>
            </div>

            {todayFittings.length === 0 ? (
              <p className="text-xs text-ink-muted py-4 text-center">
                Chưa có khách đặt lịch thử đồ hôm nay.
              </p>
            ) : (
              <div className="space-y-2.5">
                {todayFittings.slice(0, 5).map((fit) => {
                  const meta = FITTING_STATUS_META[fit.status] || FITTING_STATUS_META.CONFIRMED;
                  return (
                    <div
                      key={fit.id}
                      className="p-3 rounded-xl border border-border-default bg-surface-subtle/40 text-xs space-y-1.5"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-mono font-bold text-primary">
                          {formatTimeVi(fit.startsAt)} – {formatTimeVi(fit.endsAt)}
                        </span>
                        <Badge tone={meta.tone} size="sm">
                          {meta.label}
                        </Badge>
                      </div>
                      <p className="font-semibold text-ink">
                        {fit.customer?.contactName} ·{' '}
                        <span className="font-mono font-normal text-ink-muted">
                          {fit.customer?.contactPhone}
                        </span>
                      </p>
                      <Button
                        variant="outline"
                        size="sm"
                        className="w-full"
                        onClick={() => {
                          setWalkInPrefill({
                            name: fit.customer?.contactName,
                            phone: fit.customer?.contactPhone || undefined,
                            email: fit.customer?.contactEmail || undefined,
                            variantId: fit.items?.[0]?.variantId,
                          });
                          setIsWalkInOpen(true);
                        }}
                      >
                        Tạo đơn thuê từ lịch thử
                      </Button>
                    </div>
                  );
                })}
              </div>
            )}

            <div className="pt-2 border-t border-border-subtle space-y-2 text-xs">
              <button
                type="button"
                onClick={() => navigate(`/dashboard/${shop.slug}/inventory`)}
                className="w-full flex items-center justify-between p-2.5 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left cursor-pointer transition-colors"
              >
                <span className="flex items-center gap-2 font-medium text-ink">
                  <Package className="w-4 h-4 text-primary" />
                  Sản phẩm, Bảng giá & Tồn kho
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
              <button
                type="button"
                onClick={() => navigate(`/dashboard/${shop.slug}/schedule`)}
                className="w-full flex items-center justify-between p-2.5 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left cursor-pointer transition-colors"
              >
                <span className="flex items-center gap-2 font-medium text-ink">
                  <CalendarClock className="w-4 h-4 text-primary" />
                  Lịch trống & Phòng thử đồ
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
            </div>
          </CardContent>
        </Card>
      </div>

      <RentalOrderDetailDrawer
        order={selectedOrder}
        shopId={shop.id}
        isOpen={Boolean(selectedOrder)}
        onClose={() => setSelectedOrder(null)}
        onOrderUpdated={(updated) => {
          setOrders((prev) => prev.map((o) => (o.id === updated.id ? updated : o)));
          setSelectedOrder(updated);
        }}
      />

      <WalkInPosDrawer
        shopId={shop.id}
        isOpen={isWalkInOpen}
        prefillCustomer={walkInPrefill || undefined}
        onClose={() => {
          setIsWalkInOpen(false);
          setWalkInPrefill(null);
        }}
        onCreated={(created) => {
          setOrders((prev) => [created, ...prev]);
          setSelectedOrder(created);
          setWalkInPrefill(null);
        }}
      />
    </div>
  );
};
