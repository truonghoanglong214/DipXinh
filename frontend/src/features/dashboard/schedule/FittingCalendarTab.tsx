import React, { useState } from 'react';
import { AlertTriangle, Calendar, CheckCircle2, Clock, Plus, XCircle } from 'lucide-react';
import {
  fittingApi,
  FITTING_STATUS_META,
  type FittingAppointmentDto,
  type FittingPolicyDto,
  type FittingStatus,
} from '@/domains/rental';
import type { InventoryRowDto } from '@/domains/catalog';
import {
  Badge,
  Button,
  DataTable,
  Dialog,
  Drawer,
  FormField,
  Input,
  Select,
  Textarea,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatTimeVi } from '@/shared/utils';

export interface FittingCalendarTabProps {
  shopId: string;
  selectedDate: string;
  onDateChange: (date: string) => void;
  policy: FittingPolicyDto | null;
  appointments: FittingAppointmentDto[];
  rentalRows?: InventoryRowDto[];
  isLoading: boolean;
  onUpdateStatus: (appointmentId: string, status: FittingStatus) => void;
  onCreateRentalFromFitting: (appointment: FittingAppointmentDto) => void;
  onRefresh?: () => void;
}

export const FittingCalendarTab: React.FC<FittingCalendarTabProps> = ({
  shopId,
  selectedDate,
  onDateChange,
  policy,
  appointments,
  rentalRows = [],
  isLoading,
  onUpdateStatus,
  onCreateRentalFromFitting,
  onRefresh,
}) => {
  const { toast } = useToast();
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [createName, setCreateName] = useState('');
  const [createPhone, setCreatePhone] = useState('');
  const [createEmail, setCreateEmail] = useState('');
  const [createDateTime, setCreateDateTime] = useState(() => `${selectedDate}T10:00`);
  const [createVariantId, setCreateVariantId] = useState('');
  const [createNotes, setCreateNotes] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  const [rescheduleTarget, setRescheduleTarget] = useState<FittingAppointmentDto | null>(null);
  const [rescheduleDateTime, setRescheduleDateTime] = useState('');

  const handleCreateFitting = async () => {
    if (!createName.trim() || !createPhone.trim() || !createDateTime) {
      toast.error('Vui lòng nhập tên, SĐT và khung giờ hẹn');
      return;
    }
    setIsSubmitting(true);
    try {
      await fittingApi.createShopFitting(shopId, {
        customerName: createName.trim(),
        customerPhone: createPhone.trim(),
        customerEmail: createEmail.trim() || undefined,
        startsAt: new Date(createDateTime).toISOString(),
        variantIds: createVariantId ? [createVariantId] : [],
        notes: createNotes.trim() || undefined,
      });
      toast.success('Đã tạo lịch hẹn thử đồ');
      setIsCreateOpen(false);
      setCreateName('');
      setCreatePhone('');
      setCreateEmail('');
      setCreateNotes('');
      onRefresh?.();
    } catch (err) {
      toast.error('Không thể tạo lịch thử đồ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReschedule = async () => {
    if (!rescheduleTarget || !rescheduleDateTime) return;
    setIsSubmitting(true);
    try {
      await fittingApi.rescheduleFitting(
        shopId,
        rescheduleTarget.id,
        new Date(rescheduleDateTime).toISOString()
      );
      toast.success('Đã đổi giờ lịch hẹn thử đồ');
      setRescheduleTarget(null);
      onRefresh?.();
    } catch (err) {
      toast.error('Không thể đổi giờ hẹn', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };
  const columns: DataTableColumn<FittingAppointmentDto>[] = [
    {
      id: 'time',
      header: 'Khung giờ',
      isMobilePrimary: true,
      cell: (a) => (
        <span className="font-mono text-xs font-bold text-primary">
          {formatTimeVi(a.startsAt)} – {formatTimeVi(a.endsAt)}
        </span>
      ),
    },
    {
      id: 'customer',
      header: 'Khách hẹn thử',
      cell: (a) => (
        <div>
          <p className="text-xs font-semibold text-ink">{a.customer?.contactName || 'Khách'}</p>
          <p className="text-[11px] font-mono text-ink-muted">{a.customer?.contactPhone || '—'}</p>
        </div>
      ),
    },
    {
      id: 'items',
      header: 'Mẫu muốn thử',
      cell: (a) => {
        const hasConflict = a.items.some((i) => i.hasAvailabilityConflict);
        return (
          <div className="text-xs text-ink max-w-[260px] space-y-1">
            {a.items.length === 0 ? (
              <span className="text-ink-muted">Tư vấn trực tiếp tại tiệm</span>
            ) : (
              <p className="truncate">
                {a.items.map((i) => `${i.productTitle} (${i.sizeLabel || 'Free'})`).join(', ')}
              </p>
            )}
            {hasConflict && (
              <Badge tone="warning" size="sm">
                <AlertTriangle className="w-3 h-3 mr-1 inline" />
                Mẫu đang hết tồn vào giờ hẹn
              </Badge>
            )}
            {a.notes && <p className="text-[11px] text-ink-muted truncate">{a.notes}</p>}
          </div>
        );
      },
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (a) => {
        const meta = FITTING_STATUS_META[a.status] || FITTING_STATUS_META.CONFIRMED;
        return (
          <Badge tone={meta.tone} size="sm" withDot>
            {meta.label}
          </Badge>
        );
      },
    },
    {
      id: 'actions',
      header: 'Thao tác',
      align: 'right',
      cell: (a) => {
        const isOpen = a.status === 'CONFIRMED' || a.status === 'PENDING';
        return (
          <div className="flex flex-wrap items-center justify-end gap-1.5">
            {isOpen && (
              <>
                <Button
                  variant="outline"
                  size="sm"
                  leftIcon={<CheckCircle2 className="w-3.5 h-3.5 text-status-success" />}
                  onClick={() => onUpdateStatus(a.id, 'COMPLETED')}
                >
                  Đã đến
                </Button>
                <Button
                  variant="ghost"
                  size="sm"
                  leftIcon={<Clock className="w-3.5 h-3.5" />}
                  onClick={() => {
                    const d = new Date(a.startsAt);
                    const pad = (n: number) => String(n).padStart(2, '0');
                    setRescheduleDateTime(
                      `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
                    );
                    setRescheduleTarget(a);
                  }}
                >
                  Đổi giờ
                </Button>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => onUpdateStatus(a.id, 'NO_SHOW')}
                >
                  Không đến
                </Button>
                <Button
                  variant="ghost"
                  size="sm"
                  leftIcon={<XCircle className="w-3.5 h-3.5 text-status-danger" />}
                  onClick={() => onUpdateStatus(a.id, 'CANCELLED')}
                >
                  Hủy
                </Button>
              </>
            )}
            <Button
              variant="primary"
              size="sm"
              leftIcon={<Plus className="w-3.5 h-3.5" />}
              onClick={() => onCreateRentalFromFitting(a)}
            >
              Tạo đơn thuê
            </Button>
          </div>
        );
      },
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3 p-4 rounded-xl border border-border-default bg-surface">
        <div className="flex items-center gap-3">
          <Calendar className="w-4 h-4 text-primary shrink-0" />
          <div className="text-xs">
            <p className="font-semibold text-ink">
              Phòng thử: {policy?.slotMinutes ?? 30} phút/ca · Tối đa {policy?.capacity ?? 2} khách/khung
            </p>
            <p className="text-ink-muted">
              Lịch thử không giữ tồn kho thuê. Khi hủy hoặc đánh dấu Không đến, chỗ trống mở lại ngay trên Storefront.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <div className="w-44">
            <Input
              type="date"
              aria-label="Chọn ngày xem lịch thử đồ"
              sizeVariant="sm"
              value={selectedDate}
              onChange={(e) => e.target.value && onDateChange(e.target.value)}
            />
          </div>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="w-3.5 h-3.5" />}
            onClick={() => {
              setCreateDateTime(`${selectedDate}T10:00`);
              setIsCreateOpen(true);
            }}
          >
            Tạo lịch thử
          </Button>
        </div>
      </div>

      <DataTable
        columns={columns}
        data={appointments}
        getRowKey={(a) => a.id}
        isLoading={isLoading}
        emptyTitle="Chưa có lịch hẹn thử đồ trong ngày này"
        emptyDescription="Khách có thể đặt lịch thử trực tiếp từ trang Storefront mà không cần đăng nhập."
      />

      <Drawer
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
        size="md"
        title="Tạo lịch hẹn thử đồ tại quầy"
        description="Khách đặt qua Zalo/điện thoại — tự kiểm tra sức chứa phòng thử."
        footer={
          <div className="flex justify-end gap-2">
            <Button variant="ghost" size="sm" onClick={() => setIsCreateOpen(false)}>
              Hủy
            </Button>
            <Button variant="primary" size="sm" isLoading={isSubmitting} onClick={handleCreateFitting}>
              Lưu lịch hẹn
            </Button>
          </div>
        }
      >
        <div className="space-y-4">
          <FormField label="Tên khách hàng" required>
            <Input value={createName} onChange={(e) => setCreateName(e.target.value)} placeholder="Nguyễn Thị Lan" />
          </FormField>
          <FormField label="Số điện thoại" required>
            <Input value={createPhone} onChange={(e) => setCreatePhone(e.target.value)} placeholder="0909 123 456" />
          </FormField>
          <FormField label="Email (tuỳ chọn)">
            <Input value={createEmail} onChange={(e) => setCreateEmail(e.target.value)} placeholder="khach@example.com" />
          </FormField>
          <FormField label="Khung giờ hẹn" required>
            <Input
              type="datetime-local"
              value={createDateTime}
              onChange={(e) => setCreateDateTime(e.target.value)}
            />
          </FormField>
          <FormField label="Mẫu muốn thử (tuỳ chọn)">
            <Select
              value={createVariantId}
              onChange={(e) => setCreateVariantId(e.target.value)}
              options={[
                { value: '', label: '— Tư vấn trực tiếp tại tiệm —' },
                ...rentalRows.map((r) => ({
                  value: r.variantId,
                  label: `${r.productTitle} (${r.sizeLabel || 'Free'})`,
                })),
              ]}
            />
          </FormField>
          <FormField label="Ghi chú">
            <Textarea rows={2} value={createNotes} onChange={(e) => setCreateNotes(e.target.value)} />
          </FormField>
        </div>
      </Drawer>

      <Dialog
        isOpen={Boolean(rescheduleTarget)}
        onClose={() => setRescheduleTarget(null)}
        title="Đổi giờ hẹn thử đồ"
        description={`Khách: ${rescheduleTarget?.customer?.contactName || ''}`}
      >
        <div className="space-y-4">
          <FormField label="Khung giờ mới" required>
            <Input
              type="datetime-local"
              value={rescheduleDateTime}
              onChange={(e) => setRescheduleDateTime(e.target.value)}
            />
          </FormField>
          <div className="flex justify-end gap-2">
            <Button variant="ghost" size="sm" onClick={() => setRescheduleTarget(null)}>
              Hủy
            </Button>
            <Button variant="primary" size="sm" isLoading={isSubmitting} onClick={handleReschedule}>
              Xác nhận đổi giờ
            </Button>
          </div>
        </div>
      </Dialog>
    </div>
  );
};
