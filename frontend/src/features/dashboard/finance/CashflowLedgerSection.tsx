import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Download, Search } from 'lucide-react';
import {
  reportingApi,
  type CashflowLedgerDto,
  type CashflowLedgerEntryDto,
  type CashflowLedgerMethodFilter,
  type CashflowLedgerTypeFilter,
} from '@/domains/reporting';
import {
  Badge,
  Button,
  Card,
  CardContent,
  DataTable,
  Input,
  Select,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';

export interface CashflowLedgerSectionProps {
  shopId: string;
  shopSlug: string;
  fromDate: string;
  toDate: string;
}

const CATEGORY_META: Record<string, { label: string; tone: 'success' | 'info' | 'warning' | 'danger' | 'neutral' }> = {
  ADVANCE: { label: 'Cọc 30%', tone: 'info' },
  RENTAL_BALANCE: { label: 'Thu 70% thuê', tone: 'success' },
  SECURITY_DEPOSIT: { label: 'Cọc thế chân', tone: 'warning' },
  EXTRA_CHARGE: { label: 'Phụ thu trễ/hỏng', tone: 'danger' },
  DEPOSIT_REFUND: { label: 'Hoàn cọc thế chân', tone: 'neutral' },
  ADVANCE_REFUND: { label: 'Hoàn cọc hủy đơn', tone: 'neutral' },
  SALE_PAYMENT: { label: 'Thanh toán bán lẻ', tone: 'success' },
};

export function CashflowLedgerSection({
  shopId,
  shopSlug,
  fromDate,
  toDate,
}: CashflowLedgerSectionProps) {
  const { toast } = useToast();

  const [typeFilter, setTypeFilter] = useState<CashflowLedgerTypeFilter>('ALL');
  const [methodFilter, setMethodFilter] = useState<CashflowLedgerMethodFilter>('ALL');
  const [searchInput, setSearchInput] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [page, setPage] = useState(0);
  const [ledger, setLedger] = useState<CashflowLedgerDto | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isExporting, setIsExporting] = useState(false);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(searchInput.trim());
      setPage(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  useEffect(() => {
    setPage(0);
  }, [fromDate, toDate, typeFilter, methodFilter]);

  const loadLedger = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.getCashflowLedger(shopId, {
        from: fromDate,
        to: toDate,
        type: typeFilter,
        method: methodFilter,
        q: debouncedSearch || undefined,
        page,
        size: 25,
      });
      setLedger(data);
    } catch (err) {
      toast.error('Không thể tải sổ quỹ dòng tiền', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [debouncedSearch, fromDate, methodFilter, page, shopId, toDate, toast, typeFilter]);

  useEffect(() => {
    loadLedger();
  }, [loadLedger]);

  const handleExportCsv = async () => {
    setIsExporting(true);
    try {
      await reportingApi.downloadCashflowLedgerCsv(shopId, {
        from: fromDate,
        to: toDate,
        type: typeFilter,
        method: methodFilter,
        q: debouncedSearch || undefined,
      });
      toast.success('Đã xuất file CSV sổ quỹ đối soát');
    } catch (err) {
      toast.error('Xuất CSV thất bại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsExporting(false);
    }
  };

  const columns: DataTableColumn<CashflowLedgerEntryDto>[] = [
    {
      id: 'occurredAt',
      header: 'Thời gian',
      cell: (row) => (
        <span className="font-mono text-xs text-ink-muted whitespace-nowrap">
          {formatDateTimeVi(row.occurredAt)}
        </span>
      ),
    },
    {
      id: 'orderCode',
      header: 'Mã đơn',
      isMobilePrimary: true,
      cell: (row) => (
        <div className="flex items-center gap-2">
          <Link
            to={`/dashboard/${encodeURIComponent(shopSlug)}/orders?orderId=${encodeURIComponent(row.orderId)}`}
            className="font-mono text-xs font-semibold text-primary hover:underline"
          >
            {row.orderCode}
          </Link>
          <span className="text-[11px] text-ink-subtle">
            {row.orderType === 'RENTAL' ? 'Thuê' : 'Bán'}
          </span>
        </div>
      ),
    },
    {
      id: 'customerName',
      header: 'Khách hàng',
      cell: (row) => <span className="text-xs font-medium text-ink">{row.customerName}</span>,
    },
    {
      id: 'category',
      header: 'Hạng mục',
      cell: (row) => {
        const meta = CATEGORY_META[row.category] ?? { label: row.category, tone: 'neutral' as const };
        return <Badge tone={meta.tone}>{meta.label}</Badge>;
      },
    },
    {
      id: 'method',
      header: 'Phương thức',
      cell: (row) => (
        <Badge tone={row.method === 'BANK_TRANSFER' ? 'info' : 'neutral'}>
          {row.method === 'BANK_TRANSFER' ? 'Chuyển khoản' : 'Tiền mặt'}
        </Badge>
      ),
    },
    {
      id: 'amount',
      header: 'Số tiền',
      align: 'right',
      isMobileAction: true,
      cell: (row) => {
        const isOut = row.direction === 'OUT';
        return (
          <span
            className={
              isOut
                ? 'font-mono text-xs font-semibold tabular-nums text-status-danger-text'
                : 'font-mono text-xs font-semibold tabular-nums text-status-success-text'
            }
          >
            {isOut ? '-' : '+'}
            {formatVnd(row.amount)}
          </span>
        );
      },
    },
    {
      id: 'externalReference',
      header: 'Mã tham chiếu',
      hideOnMobile: true,
      cell: (row) => (
        <span className="font-mono text-xs text-ink-subtle">
          {row.externalReference || '—'}
        </span>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      {/* Filter Bar */}
      <Card className="border-border-default bg-surface">
        <CardContent className="flex flex-col gap-3 p-4 lg:flex-row lg:items-center lg:justify-between">
          <div className="grid flex-1 grid-cols-1 gap-2.5 sm:grid-cols-3">
            <Select
              value={typeFilter}
              onChange={(e) => setTypeFilter(e.target.value as CashflowLedgerTypeFilter)}
              aria-label="Lọc theo loại giao dịch"
            >
              <option value="ALL">Tất cả giao dịch</option>
              <option value="COLLECTION">Thu tiền thuê & cọc</option>
              <option value="REFUND">Hoàn cọc & hủy đơn</option>
              <option value="SALE">Bán hàng</option>
            </Select>

            <Select
              value={methodFilter}
              onChange={(e) => setMethodFilter(e.target.value as CashflowLedgerMethodFilter)}
              aria-label="Lọc theo phương thức thanh toán"
            >
              <option value="ALL">Tất cả phương thức</option>
              <option value="BANK_TRANSFER">Chuyển khoản ngân hàng</option>
              <option value="CASH">Tiền mặt tại quầy</option>
            </Select>

            <div className="relative">
              <Search
                className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-ink-subtle"
                aria-hidden="true"
              />
              <Input
                value={searchInput}
                onChange={(e) => setSearchInput(e.target.value)}
                placeholder="Tìm mã đơn hoặc tên khách..."
                className="pl-8"
              />
            </div>
          </div>

          <Button
            variant="outline"
            size="sm"
            leftIcon={<Download className="h-3.5 w-3.5" />}
            onClick={handleExportCsv}
            isLoading={isExporting}
          >
            Xuất CSV đối soát
          </Button>
        </CardContent>
      </Card>

      {/* Summary Strip */}
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <Card className="border-status-success-border bg-status-success-soft/50">
          <CardContent className="flex items-center justify-between p-4">
            <span className="text-xs font-medium text-status-success-text">Tổng thu (+)</span>
            <span className="font-mono text-base font-semibold tabular-nums text-status-success-text">
              +{formatVnd(ledger?.totalIn ?? 0)}
            </span>
          </CardContent>
        </Card>
        <Card className="border-status-danger-border bg-status-danger-soft/50">
          <CardContent className="flex items-center justify-between p-4">
            <span className="text-xs font-medium text-status-danger-text">Tổng chi (-)</span>
            <span className="font-mono text-base font-semibold tabular-nums text-status-danger-text">
              -{formatVnd(ledger?.totalOut ?? 0)}
            </span>
          </CardContent>
        </Card>
        <Card className="border-primary-border bg-primary-soft/50">
          <CardContent className="flex items-center justify-between p-4">
            <span className="text-xs font-medium text-primary">Ròng kỳ này</span>
            <span className="font-mono text-base font-semibold tabular-nums text-primary">
              {formatVnd(ledger?.netAmount ?? 0)}
            </span>
          </CardContent>
        </Card>
      </div>

      {/* Ledger DataTable */}
      <Card className="border-border-default bg-surface overflow-hidden">
        <DataTable
          data={ledger?.items ?? []}
          columns={columns}
          getRowKey={(row) => `${row.orderType}-${row.id}`}
          isLoading={isLoading}
          emptyTitle="Chưa có giao dịch phát sinh"
          emptyDescription="Thay đổi bộ lọc loại giao dịch, phương thức hoặc khoảng ngày để xem sổ quỹ."
          pagination={
            ledger && ledger.totalPages > 0
              ? {
                  currentPage: ledger.page + 1,
                  totalPages: ledger.totalPages,
                  totalItems: ledger.totalElements,
                  pageSize: ledger.size,
                  onPageChange: (nextPage) => setPage(nextPage - 1),
                }
              : undefined
          }
        />
      </Card>
    </div>
  );
}
