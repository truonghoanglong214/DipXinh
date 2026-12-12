import React from 'react';
import { Calendar, CheckCircle2, Plus, XCircle } from 'lucide-react';
import {
  FITTING_STATUS_META,
  type FittingAppointmentDto,
  type FittingPolicyDto,
  type FittingStatus,
} from '@/domains/rental';
import { Badge, Button, DataTable, Input, type DataTableColumn } from '@/shared/ui';
import { formatTimeVi } from '@/shared/utils';

export interface FittingCalendarTabProps {
  selectedDate: string;
  onDateChange: (date: string) => void;
  policy: FittingPolicyDto | null;
  appointments: FittingAppointmentDto[];
  isLoading: boolean;
  onUpdateStatus: (appointmentId: string, status: FittingStatus) => void;
  onCreateRentalFromFitting: (appointment: FittingAppointmentDto) => void;
}

export const FittingCalendarTab: React.FC<FittingCalendarTabProps> = ({
  selectedDate,
  onDateChange,
  policy,
  appointments,
  isLoading,
  onUpdateStatus,
  onCreateRentalFromFitting,
}) => {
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
      cell: (a) => (
        <div className="text-xs text-ink max-w-[240px]">
          {a.items.length === 0 ? (
            <span className="text-ink-muted">Tư vấn trực tiếp tại tiệm</span>
          ) : (
            <p className="truncate">
              {a.items.map((i) => `${i.productTitle} (${i.sizeLabel || 'Free'})`).join(', ')}
            </p>
          )}
          {a.notes && <p className="text-[11px] text-ink-muted truncate mt-0.5">{a.notes}</p>}
        </div>
      ),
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

        <div className="w-44">
          <Input
            type="date"
            aria-label="Chọn ngày xem lịch thử đồ"
            sizeVariant="sm"
            value={selectedDate}
            onChange={(e) => e.target.value && onDateChange(e.target.value)}
          />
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
    </div>
  );
};
