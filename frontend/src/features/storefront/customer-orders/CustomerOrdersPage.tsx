import React, { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, RefreshCw } from 'lucide-react';
import {
  bookingApi,
  HOLD_STAGE_META,
  RENTAL_STATUS_META,
  type RentalOrderDto,
} from '@/domains/rental';
import { SALE_STATUS_META, salesApi, type SaleOrderDto } from '@/domains/sales';
import { MoneySummaryList, PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  Input,
  LoadingState,
  Tabs,
  useToast,
} from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';

export const CustomerOrdersPage: React.FC = () => {
  const { toast } = useToast();
  const [activeTab, setActiveTab] = useState<'rental' | 'sale'>('rental');
  const [orders, setOrders] = useState<RentalOrderDto[]>([]);
  const [saleOrders, setSaleOrders] = useState<SaleOrderDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [proofByOrder, setProofByOrder] = useState<Record<string, string>>({});
  const [reportingId, setReportingId] = useState<string | null>(null);

  const loadOrders = useCallback(async () => {
    setIsLoading(true);
    try {
      const [rentalList, saleList] = await Promise.all([
        bookingApi.listMyOrders(),
        salesApi.listMyOrders().catch(() => []),
      ]);
      setOrders(rentalList);
      setSaleOrders(saleList);
    } catch (err) {
      toast.error('Không thể tải danh sách đơn hàng của bạn', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    loadOrders();
  }, [loadOrders]);

  const handleReportTransfer = async (orderId: string) => {
    setReportingId(orderId);
    try {
      const updated = await bookingApi.reportTransfer(
        orderId,
        proofByOrder[orderId]?.trim() || undefined
      );
      setOrders((prev) => prev.map((o) => (o.id === updated.id ? updated : o)));
      toast.success(`Đã báo chuyển khoản cho đơn ${updated.publicCode}`);
    } catch (err) {
      toast.error('Không thể gửi báo chuyển khoản', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setReportingId(null);
    }
  };

  const handleReportSaleTransfer = async (orderId: string) => {
    setReportingId(orderId);
    try {
      const updated = await salesApi.reportTransfer(
        orderId,
        proofByOrder[orderId]?.trim() || undefined
      );
      setSaleOrders((prev) => prev.map((o) => (o.id === updated.id ? updated : o)));
      toast.success(`Đã báo chuyển khoản cho đơn mua ${updated.publicCode}`);
    } catch (err) {
      toast.error('Không thể gửi báo chuyển khoản', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setReportingId(null);
    }
  };

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans py-8 px-4 sm:px-6">
      <div className="max-w-4xl mx-auto space-y-6">
        <PageHeader
          backAction={
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              Về trang chủ
            </Link>
          }
          title="Đơn hàng & Tiền cọc của tôi"
          subtitle="Theo dõi tiến độ giữ chỗ, giao nhận trang phục và đối soát tiền cọc thế chân minh bạch."
          actions={
            <div className="flex flex-wrap items-center gap-2">
              <Link to="/dashboard/select-shop">
                <Button variant="ghost" size="sm">
                  Mở cửa hàng trên DịpXinh →
                </Button>
              </Link>
              <Button
                variant="outline"
                size="sm"
                leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
                onClick={loadOrders}
                disabled={isLoading}
              >
                Làm mới
              </Button>
            </div>
          }
        />

        <Tabs
          activeId={activeTab}
          onChange={(id) => setActiveTab(id as 'rental' | 'sale')}
          items={[
            { id: 'rental', label: 'Đơn Cho Thuê', count: orders.length },
            { id: 'sale', label: 'Đơn Mua Hàng', count: saleOrders.length },
          ]}
        />

        {activeTab === 'sale' ? (
          isLoading ? (
            <LoadingState message="Đang tải đơn mua hàng của bạn..." />
          ) : saleOrders.length === 0 ? (
            <Card>
              <CardContent className="p-10 text-center space-y-3">
                <p className="text-sm font-semibold text-ink">Bạn chưa có đơn mua hàng nào</p>
                <p className="text-xs text-ink-muted">
                  Chọn chế độ Mua sở hữu trên Storefront để đặt mua trang phục yêu thích.
                </p>
                <Link to="/">
                  <Button variant="primary" size="sm">
                    Về trang chủ
                  </Button>
                </Link>
              </CardContent>
            </Card>
          ) : (
            <div className="space-y-4">
              {saleOrders.map((order) => {
                const statusMeta = SALE_STATUS_META[order.status] || SALE_STATUS_META.PENDING_PAYMENT;
                return (
                  <Card key={order.id}>
                    <CardContent className="p-5 space-y-4">
                      <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-border-subtle">
                        <div className="flex items-center gap-2.5">
                          <span className="font-mono text-sm font-bold text-primary">
                            {order.publicCode}
                          </span>
                          <Badge tone={statusMeta.tone} size="sm" withDot>
                            {statusMeta.label}
                          </Badge>
                          {order.shopName && (
                            <span className="text-xs text-ink-muted">{order.shopName}</span>
                          )}
                        </div>
                        <span className="text-xs font-mono text-ink-muted">
                          {formatDateTimeVi(order.createdAt)}
                        </span>
                      </div>

                      <div className="space-y-2 text-xs">
                        {order.items.map((item) => (
                          <div key={item.id} className="flex items-center justify-between gap-3">
                            <span className="text-ink font-medium">
                              {item.productTitle} (Size {item.sizeLabel || 'Free'}) × {item.quantity}
                            </span>
                            <span className="font-mono text-ink-muted">
                              {formatVnd(item.lineTotal)}
                            </span>
                          </div>
                        ))}
                      </div>

                      <MoneySummaryList
                        items={[
                          { id: 'sub', label: 'Tạm tính sản phẩm', amount: order.subtotalAmount },
                          { id: 'ship', label: 'Phí giao hàng', amount: order.shippingFee, tone: 'muted' },
                          {
                            id: 'total',
                            label: 'Tổng đơn hàng',
                            amount: order.totalAmount,
                            tone: 'primary',
                            isTotal: true,
                            isDividerBefore: true,
                          },
                        ]}
                      />

                      {order.status === 'PENDING_PAYMENT' && !order.transferReportedAt && (
                        <div className="flex flex-col sm:flex-row gap-2 pt-1">
                          <Input
                            value={proofByOrder[order.id] || ''}
                            onChange={(e) =>
                              setProofByOrder((prev) => ({
                                ...prev,
                                [order.id]: e.target.value,
                              }))
                            }
                            placeholder="Nhập mã giao dịch chuyển khoản (tùy chọn)..."
                          />
                          <Button
                            variant="primary"
                            size="md"
                            isLoading={reportingId === order.id}
                            onClick={() => handleReportSaleTransfer(order.id)}
                            className="shrink-0"
                          >
                            Tôi Đã Chuyển Khoản
                          </Button>
                        </div>
                      )}
                    </CardContent>
                  </Card>
                );
              })}
            </div>
          )
        ) : isLoading ? (
          <LoadingState message="Đang tải đơn thuê của bạn..." />
        ) : orders.length === 0 ? (
          <Card>
            <CardContent className="p-10 text-center space-y-3">
              <p className="text-sm font-semibold text-ink">Bạn chưa có đơn thuê nào</p>
              <p className="text-xs text-ink-muted">
                Khám phá bộ sưu tập áo dài & đầm dự tiệc để đặt giữ chỗ ngay.
              </p>
              <Link to="/">
                <Button variant="primary" size="sm">
                  Về trang chủ
                </Button>
              </Link>
            </CardContent>
          </Card>
        ) : (
          <div className="space-y-4">
            {orders.map((order) => {
              const statusMeta = RENTAL_STATUS_META[order.status] || RENTAL_STATUS_META.PENDING_PAYMENT;
              const holdMeta = HOLD_STAGE_META[order.holdStage];
              let bank: { bankName?: string; accountNumber?: string; accountName?: string } = {};
              if (order.bankAccountInfo) {
                try {
                  bank = JSON.parse(order.bankAccountInfo) as typeof bank;
                } catch {
                  bank = {};
                }
              }

              return (
                <Card key={order.id}>
                  <CardContent className="p-5 space-y-4">
                    <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-border-subtle">
                      <div className="flex items-center gap-2.5">
                        <span className="font-mono text-sm font-bold text-primary">
                          {order.publicCode}
                        </span>
                        <Badge tone={statusMeta.tone} size="sm" withDot>
                          {statusMeta.label}
                        </Badge>
                        {order.status === 'PENDING_PAYMENT' && holdMeta && (
                          <Badge tone={holdMeta.tone} size="sm">
                            {holdMeta.label}
                          </Badge>
                        )}
                      </div>
                      <span className="text-xs font-mono text-ink-muted">
                        Nhận: {formatDateTimeVi(order.pickupAt)} → Trả: {formatDateTimeVi(order.returnDueAt)}
                      </span>
                    </div>

                    <div className="space-y-2 text-xs">
                      {order.items.map((item) => (
                        <div key={item.id} className="flex items-center justify-between gap-3">
                          <span className="text-ink font-medium">
                            {item.productTitle} (Size {item.sizeLabel || 'Free'}) × {item.quantity}
                          </span>
                          <span className="font-mono text-ink-muted">
                            {formatVnd(item.lineRentalTotal)}
                          </span>
                        </div>
                      ))}
                    </div>

                    <MoneySummaryList
                      items={[
                        { id: 'rent', label: 'Tiền thuê đã thanh toán', amount: order.rentalPaid },
                        {
                          id: 'dep',
                          label: 'Cọc thế chân đang giữ',
                          amount:
                            order.status === 'IN_PROGRESS'
                              ? order.depositCollected
                              : 0,
                          tone: 'muted',
                        },
                        ...(order.status === 'COMPLETED'
                          ? [
                              {
                                id: 'refund',
                                label:
                                  order.extraChargeCollected > 0
                                    ? 'Phí phát sinh đã đóng bù'
                                    : 'Cọc đã hoàn lại',
                                amount:
                                  order.extraChargeCollected > 0
                                    ? order.extraChargeCollected
                                    : order.depositRefunded,
                                tone: (order.extraChargeCollected > 0 ? 'danger' : 'success') as 'danger' | 'success',
                                isTotal: true,
                                isDividerBefore: true,
                              },
                            ]
                          : []),
                      ]}
                    />

                    {order.status === 'PENDING_PAYMENT' &&
                      order.holdStage === 'AWAITING_TRANSFER' && (
                        <div className="space-y-2 pt-1">
                          {bank.accountNumber && (
                            <div className="p-3 rounded-lg bg-surface-subtle border border-border-default text-xs text-ink-muted">
                              Chuyển khoản cọc 30% ({formatVnd(order.advanceRequired)}) tới:{' '}
                              <strong className="text-ink">{bank.bankName || 'Ngân hàng'}</strong> · STK:{' '}
                              <span className="font-mono font-semibold text-ink">{bank.accountNumber}</span>{' '}
                              {bank.accountName ? `(${bank.accountName})` : ''}
                            </div>
                          )}
                          <div className="flex flex-col sm:flex-row gap-2">
                          <Input
                            value={proofByOrder[order.id] || ''}
                            onChange={(e) =>
                              setProofByOrder((prev) => ({
                                ...prev,
                                [order.id]: e.target.value,
                              }))
                            }
                            placeholder="Nhập mã giao dịch chuyển khoản (tùy chọn)..."
                          />
                          <Button
                            variant="primary"
                            size="md"
                            isLoading={reportingId === order.id}
                            onClick={() => handleReportTransfer(order.id)}
                            className="shrink-0"
                          >
                            Tôi Đã Chuyển Khoản
                          </Button>
                          </div>
                        </div>
                      )}
                  </CardContent>
                </Card>
              );
            })}
          </div>
        )}
      </div>
    </main>
  );
};
