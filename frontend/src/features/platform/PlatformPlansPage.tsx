import React, { useCallback, useEffect, useState } from 'react';
import { Check, Edit3, Plus, RefreshCw } from 'lucide-react';
import { reportingApi, type PlatformPlanDto } from '@/domains/reporting';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  DataTable,
  Dialog,
  FormField,
  Input,
  Switch,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

interface PlanFormState {
  id?: string;
  code: string;
  name: string;
  staffLimit: string;
  productLimit: string;
  pricePerMonth: string;
  isActive: boolean;
}

const EMPTY_FORM: PlanFormState = {
  code: '',
  name: '',
  staffLimit: '5',
  productLimit: '100',
  pricePerMonth: '0',
  isActive: true,
};

export const PlatformPlansPage: React.FC = () => {
  const { toast } = useToast();
  const [plans, setPlans] = useState<PlatformPlanDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [form, setForm] = useState<PlanFormState>(EMPTY_FORM);
  const [isSaving, setIsSaving] = useState(false);

  const loadPlans = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.listPlatformPlans();
      setPlans(data);
    } catch (err) {
      toast.error('Không thể tải danh sách gói dịch vụ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    void loadPlans();
  }, [loadPlans]);

  const openCreate = () => {
    setForm(EMPTY_FORM);
    setIsDialogOpen(true);
  };

  const openEdit = (plan: PlatformPlanDto) => {
    setForm({
      id: plan.id,
      code: plan.code,
      name: plan.name,
      staffLimit: String(plan.staffLimit),
      productLimit: String(plan.productLimit),
      pricePerMonth: String(plan.pricePerMonth ?? 0),
      isActive: plan.isActive,
    });
    setIsDialogOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const staffLimit = Number(form.staffLimit);
    const productLimit = Number(form.productLimit);
    const pricePerMonth = Number(form.pricePerMonth);
    if (!form.name.trim() || (!form.id && !form.code.trim())) {
      toast.error('Vui lòng nhập đầy đủ mã gói và tên gói');
      return;
    }
    if (
      Number.isNaN(staffLimit) ||
      staffLimit < 0 ||
      Number.isNaN(productLimit) ||
      productLimit < 0 ||
      Number.isNaN(pricePerMonth) ||
      pricePerMonth < 0
    ) {
      toast.error('Hạn mức và giá tháng phải là số >= 0');
      return;
    }

    setIsSaving(true);
    try {
      if (form.id) {
        const updated = await reportingApi.updatePlatformPlan(form.id, {
          name: form.name.trim(),
          staffLimit,
          productLimit,
          pricePerMonth,
          isActive: form.isActive,
        });
        setPlans((prev) => prev.map((p) => (p.id === updated.id ? updated : p)));
        toast.success(`Đã cập nhật gói ${updated.code}`);
      } else {
        const created = await reportingApi.createPlatformPlan({
          code: form.code.trim().toUpperCase(),
          name: form.name.trim(),
          staffLimit,
          productLimit,
          pricePerMonth,
          isActive: form.isActive,
        });
        setPlans((prev) => [...prev, created]);
        toast.success(`Đã tạo gói mới ${created.code}`);
      }
      setIsDialogOpen(false);
    } catch (err) {
      toast.error('Không thể lưu gói dịch vụ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSaving(false);
    }
  };

  const columns: DataTableColumn<PlatformPlanDto>[] = [
    {
      id: 'code',
      header: 'Mã & Tên gói',
      isMobilePrimary: true,
      cell: (p) => (
        <div>
          <span className="font-mono font-semibold text-xs text-primary bg-primary-soft px-2 py-0.5 rounded">
            {p.code}
          </span>
          <p className="text-sm font-semibold text-ink mt-1">{p.name}</p>
        </div>
      ),
    },
    {
      id: 'limits',
      header: 'Hạn mức (Nhân sự / Sản phẩm)',
      cell: (p) => (
        <div className="text-sm font-mono tabular-nums text-ink">
          {p.staffLimit} NV · {p.productLimit} SP
        </div>
      ),
    },
    {
      id: 'price',
      header: 'Giá mỗi tháng',
      cell: (p) => (
        <span className="font-mono tabular-nums font-semibold text-ink">
          {p.pricePerMonth != null ? formatVnd(p.pricePerMonth) : 'Miễn phí'}
        </span>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (p) =>
        p.isActive ? (
          <Badge tone="success" size="sm" withDot>
            Đang mở bán
          </Badge>
        ) : (
          <Badge tone="warning" size="sm">
            Tạm ẩn
          </Badge>
        ),
    },
    {
      id: 'actions',
      header: 'Thao tác',
      align: 'right',
      isMobileAction: true,
      cell: (p) => (
        <Button size="sm" variant="outline" onClick={() => openEdit(p)}>
          <Edit3 className="w-3.5 h-3.5 mr-1" />
          Chỉnh sửa
        </Button>
      ),
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Quản Lý Gói Dịch Vụ (SaaS Plans)"
        subtitle="Tạo mới hoặc điều chỉnh hạn mức nhân sự, sản phẩm và giá cước theo tháng cho các gói dịch vụ."
        actions={
          <div className="flex items-center gap-2">
            <Button variant="outline" size="sm" onClick={() => void loadPlans()} disabled={isLoading}>
              <RefreshCw className={`w-4 h-4 mr-1.5 ${isLoading ? 'animate-spin' : ''}`} />
              Làm mới
            </Button>
            <Button variant="primary" size="sm" onClick={openCreate}>
              <Plus className="w-4 h-4 mr-1.5" />
              Tạo gói mới
            </Button>
          </div>
        }
      />

      <DataTable
        columns={columns}
        data={plans}
        getRowKey={(p) => p.id}
        isLoading={isLoading}
        emptyTitle="Chưa có gói dịch vụ nào"
        emptyDescription="Bấm Tạo gói mới để thiết lập bảng giá SaaS."
      />

      <Dialog
        isOpen={isDialogOpen}
        onClose={() => setIsDialogOpen(false)}
        title={form.id ? `Chỉnh sửa gói ${form.code}` : 'Tạo gói dịch vụ mới'}
        description="Hạn mức mới áp dụng cho tất cả cửa hàng đang sử dụng gói này."
      >
        <form onSubmit={handleSave} className="space-y-4">
          {!form.id && (
            <FormField label="Mã gói (viết hoa, không dấu)" required>
              <Input
                value={form.code}
                onChange={(e) => setForm((f) => ({ ...f, code: e.target.value.toUpperCase() }))}
                placeholder="VD: PRO_PLUS"
                required
              />
            </FormField>
          )}
          <FormField label="Tên hiển thị" required>
            <Input
              value={form.name}
              onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
              placeholder="VD: Gói Chuyên Nghiệp"
              required
            />
          </FormField>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <FormField label="Giới hạn nhân sự" required>
              <Input
                type="number"
                min={0}
                value={form.staffLimit}
                onChange={(e) => setForm((f) => ({ ...f, staffLimit: e.target.value }))}
                required
              />
            </FormField>
            <FormField label="Giới hạn sản phẩm" required>
              <Input
                type="number"
                min={0}
                value={form.productLimit}
                onChange={(e) => setForm((f) => ({ ...f, productLimit: e.target.value }))}
                required
              />
            </FormField>
          </div>
          <FormField label="Giá / tháng (VNĐ)" required>
            <Input
              type="number"
              min={0}
              step={1000}
              value={form.pricePerMonth}
              onChange={(e) => setForm((f) => ({ ...f, pricePerMonth: e.target.value }))}
              required
            />
          </FormField>
          <div className="flex items-center justify-between pt-1">
            <span className="text-sm font-medium text-ink">Đang mở bán (Active)</span>
            <Switch
              checked={form.isActive}
              onChange={(checked) => setForm((f) => ({ ...f, isActive: checked }))}
            />
          </div>
          <div className="flex items-center justify-end gap-2 pt-3 border-t border-border-default">
            <Button
              type="button"
              variant="outline"
              onClick={() => setIsDialogOpen(false)}
              disabled={isSaving}
            >
              Hủy
            </Button>
            <Button type="submit" variant="primary" isLoading={isSaving}>
              <Check className="w-4 h-4 mr-1.5" />
              Lưu gói
            </Button>
          </div>
        </form>
      </Dialog>
    </div>
  );
};
