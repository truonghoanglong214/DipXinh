import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useOutletContext, useSearchParams } from 'react-router-dom';
import { RefreshCw } from 'lucide-react';
import { inventoryApi, type InventoryRowDto } from '@/domains/catalog';
import {
  bookingApi,
  fittingApi,
  type FittingAppointmentDto,
  type FittingPolicyDto,
  type FittingStatus,
  type RentalOrderDto,
} from '@/domains/rental';
import type { Shop } from '@/domains/tenant';
import { PageHeader } from '@/shared/patterns';
import { Button, Tabs, useToast } from '@/shared/ui';
import { WalkInPosDrawer } from '../orders/WalkInPosDrawer';
import { FittingCalendarTab } from './FittingCalendarTab';
import { RentalStockCalendarTab } from './RentalStockCalendarTab';

function todayIso(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export const SchedulePage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { toast } = useToast();

  const [activeTab, setActiveTab] = useState<'stock' | 'fittings'>(() =>
    searchParams.get('tab') === 'fittings' ? 'fittings' : 'stock'
  );
  const [selectedDate, setSelectedDate] = useState<string>(() => todayIso());
  const [inventoryRows, setInventoryRows] = useState<InventoryRowDto[]>([]);
  const [orders, setOrders] = useState<RentalOrderDto[]>([]);
  const [appointments, setAppointments] = useState<FittingAppointmentDto[]>([]);
  const [policy, setPolicy] = useState<FittingPolicyDto | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  const [walkInPrefill, setWalkInPrefill] = useState<{
    name?: string;
    phone?: string;
    email?: string;
    variantId?: string;
    variantIds?: string[];
  } | null>(null);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    try {
      const [inv, ord, fit, pol] = await Promise.all([
        inventoryApi.getInventorySnapshot(shop.id),
        bookingApi.listOrders(shop.id),
        fittingApi.listShopFittings(shop.id, selectedDate),
        fittingApi.getFittingPolicy(shop.id),
      ]);
      setInventoryRows(inv);
      setOrders(ord);
      setAppointments(fit);
      setPolicy(pol);
    } catch (err) {
      toast.error('Không thể tải dữ liệu lịch trình', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [selectedDate, shop.id, toast]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const rentalRows = useMemo(
    () => inventoryRows.filter((r) => r.supportsRental),
    [inventoryRows]
  );

  const handleUpdateFittingStatus = async (appointmentId: string, status: FittingStatus) => {
    try {
      const updated = await fittingApi.updateFittingStatus(shop.id, appointmentId, status);
      setAppointments((prev) => prev.map((a) => (a.id === updated.id ? updated : a)));
      toast.success('Đã cập nhật trạng thái lịch thử đồ');
    } catch (err) {
      toast.error('Không thể cập nhật trạng thái', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader
        title="Lịch tồn thuê & Phòng thử đồ"
        subtitle="Theo dõi số chiếc còn trống theo ngày và quản lý các ca hẹn thử đồ tại cửa hàng."
        actions={
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
            onClick={loadData}
            disabled={isLoading}
          >
            Làm mới
          </Button>
        }
      />

      <Tabs
        activeId={activeTab}
        onChange={(id) => setActiveTab(id as 'stock' | 'fittings')}
        items={[
          { id: 'stock', label: 'Lịch Tồn Thuê Theo Ngày', count: rentalRows.length },
          { id: 'fittings', label: 'Lịch Hẹn Thử Đồ', count: appointments.length },
        ]}
      />

      {activeTab === 'stock' ? (
        <RentalStockCalendarTab
          shopId={shop.id}
          shopSlug={shop.slug}
          postReturnBufferHours={shop.postReturnBufferHours ?? 24}
          rentalRows={rentalRows}
          orders={orders}
        />
      ) : (
        <FittingCalendarTab
          shopId={shop.id}
          selectedDate={selectedDate}
          onDateChange={setSelectedDate}
          policy={policy}
          appointments={appointments}
          rentalRows={rentalRows}
          isLoading={isLoading}
          onUpdateStatus={handleUpdateFittingStatus}
          onRefresh={loadData}
          onCreateRentalFromFitting={(app) =>
            setWalkInPrefill({
              name: app.customer?.contactName,
              phone: app.customer?.contactPhone || undefined,
              email: app.customer?.contactEmail || undefined,
              variantId: app.items?.[0]?.variantId,
              variantIds: app.items?.map((i) => i.variantId),
            })
          }
        />
      )}

      <WalkInPosDrawer
        shopId={shop.id}
        isOpen={Boolean(walkInPrefill)}
        onClose={() => setWalkInPrefill(null)}
        prefillCustomer={walkInPrefill || undefined}
        onCreated={(created) => {
          setWalkInPrefill(null);
          navigate(`/dashboard/${shop.slug}/orders?orderId=${created.id}`);
        }}
      />
    </div>
  );
};
