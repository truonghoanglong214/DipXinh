import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useOutletContext, useSearchParams } from 'react-router-dom';
import { Copy, RefreshCw, Trash2, UserPlus, Users } from 'lucide-react';
import {
  bookingApi,
  fittingApi,
  FITTING_STATUS_META,
  RENTAL_STATUS_META,
  type CustomerSummaryDto,
  type FittingAppointmentDto,
  type RentalOrderDto,
} from '@/domains/rental';
import { SALE_STATUS_META, salesApi, type SaleOrderDto } from '@/domains/sales';
import type { DomainRole } from '@/domains/auth';
import {
  staffApi,
  type Shop,
  type ShopInvitationItem,
  type ShopMemberItem,
} from '@/domains/tenant';
import { AuditConfirmDialog, FilterToolbar, PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  DataTable,
  Dialog,
  Drawer,
  FormField,
  Input,
  Select,
  Tabs,
  Textarea,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';

const ROLE_LABEL: Record<string, string> = {
  OWNER: 'Chủ cửa hàng',
  MANAGER: 'Quản lý',
  STAFF: 'Nhân viên',
};

export const CustomersStaffPage: React.FC = () => {
  const { shop, currentRole } = useOutletContext<{ shop: Shop; currentRole?: DomainRole }>();
  const [searchParams] = useSearchParams();
  const { toast } = useToast();

  const canManageStaff = currentRole !== 'SHOP_STAFF';
  const [activeTab, setActiveTab] = useState<'customers' | 'staff'>(() =>
    searchParams.get('tab') === 'staff' && canManageStaff ? 'staff' : 'customers'
  );

  // Customers state
  const [customerSearch, setCustomerSearch] = useState('');
  const [customers, setCustomers] = useState<CustomerSummaryDto[]>([]);
  const [isLoadingCustomers, setIsLoadingCustomers] = useState(true);
  const [selectedCustomer, setSelectedCustomer] = useState<CustomerSummaryDto | null>(null);
  const [customerDrawerTab, setCustomerDrawerTab] = useState<'rentals' | 'sales' | 'fittings'>('rentals');
  const [customerOrders, setCustomerOrders] = useState<RentalOrderDto[]>([]);
  const [customerSaleOrders, setCustomerSaleOrders] = useState<SaleOrderDto[]>([]);
  const [customerFittings, setCustomerFittings] = useState<FittingAppointmentDto[]>([]);
  const [crmName, setCrmName] = useState('');
  const [crmPhone, setCrmPhone] = useState('');
  const [crmEmail, setCrmEmail] = useState('');
  const [crmMeasurements, setCrmMeasurements] = useState('{}');
  const [crmNotes, setCrmNotes] = useState('');
  const [crmRiskFlag, setCrmRiskFlag] = useState('NONE');
  const [isSavingCrm, setIsSavingCrm] = useState(false);

  // Staff state
  const [members, setMembers] = useState<ShopMemberItem[]>([]);
  const [invitations, setInvitations] = useState<ShopInvitationItem[]>([]);
  const [isLoadingStaff, setIsLoadingStaff] = useState(false);

  // Invite Modal
  const [isInviteOpen, setIsInviteOpen] = useState(false);
  const [inviteEmail, setInviteEmail] = useState('');
  const [inviteRole, setInviteRole] = useState<'MANAGER' | 'STAFF'>('STAFF');
  const [lastInviteToken, setLastInviteToken] = useState<string | null>(null);
  const [isInviting, setIsInviting] = useState(false);

  // Member disable confirm
  const [memberToToggle, setMemberToToggle] = useState<ShopMemberItem | null>(null);

  const loadCustomers = useCallback(async () => {
    setIsLoadingCustomers(true);
    try {
      const list = await bookingApi.searchCustomers(shop.id);
      setCustomers(list);
    } catch {
      setCustomers([]);
    } finally {
      setIsLoadingCustomers(false);
    }
  }, [shop.id]);

  const loadStaff = useCallback(async () => {
    if (!canManageStaff) return;
    setIsLoadingStaff(true);
    try {
      const [m, inv] = await Promise.all([
        staffApi.listMembers(shop.id),
        staffApi.listInvitations(shop.id),
      ]);
      setMembers(m);
      setInvitations(inv);
    } catch (err) {
      toast.error('Không thể tải danh sách nhân sự', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoadingStaff(false);
    }
  }, [canManageStaff, shop.id, toast]);

  useEffect(() => {
    if (!canManageStaff && activeTab === 'staff') {
      setActiveTab('customers');
    }
  }, [activeTab, canManageStaff]);

  useEffect(() => {
    setSelectedCustomer(null);
    setCustomerOrders([]);
  }, [shop.id]);

  useEffect(() => {
    loadCustomers();
    loadStaff();
  }, [loadCustomers, loadStaff]);

  useEffect(() => {
    const paramCustId = searchParams.get('customer');
    if (paramCustId && customers.length > 0 && !selectedCustomer) {
      const matched = customers.find((c) => c.id === paramCustId);
      if (matched) setSelectedCustomer(matched);
    }
  }, [customers, searchParams, selectedCustomer]);

  useEffect(() => {
    if (!selectedCustomer) return;
    setCrmName(selectedCustomer.contactName || '');
    setCrmPhone(selectedCustomer.contactPhone || '');
    setCrmEmail(selectedCustomer.contactEmail || '');
    setCrmMeasurements(selectedCustomer.measurements || '{}');
    setCrmNotes(selectedCustomer.crmNotes || '');
    setCrmRiskFlag(selectedCustomer.riskFlag || 'NONE');
    setCustomerDrawerTab('rentals');

    Promise.allSettled([
      bookingApi.listOrders(shop.id, { customerId: selectedCustomer.id }),
      salesApi.listShopOrders(shop.id, { customerId: selectedCustomer.id }),
      fittingApi.listShopFittings(shop.id, undefined, selectedCustomer.id),
    ]).then(([rRes, sRes, fRes]) => {
      setCustomerOrders(rRes.status === 'fulfilled' ? rRes.value : []);
      setCustomerSaleOrders(sRes.status === 'fulfilled' ? sRes.value : []);
      setCustomerFittings(fRes.status === 'fulfilled' ? fRes.value : []);
    });
  }, [selectedCustomer, shop.id]);

  const handleSaveCrm = async () => {
    if (!selectedCustomer) return;
    setIsSavingCrm(true);
    try {
      const updated = await bookingApi.updateCustomer(shop.id, selectedCustomer.id, {
        contactName: crmName.trim(),
        contactPhone: crmPhone.trim(),
        contactEmail: crmEmail.trim() || undefined,
        measurements: crmMeasurements.trim() || '{}',
        crmNotes: crmNotes.trim() || undefined,
        riskFlag: crmRiskFlag,
      });
      setCustomers((prev) => prev.map((c) => (c.id === updated.id ? updated : c)));
      setSelectedCustomer(updated);
      toast.success('Đã cập nhật hồ sơ CRM khách hàng');
    } catch (err) {
      toast.error('Không thể lưu hồ sơ khách hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSavingCrm(false);
    }
  };

  const filteredCustomers = useMemo(() => {
    const q = customerSearch.trim().toLowerCase();
    if (!q) return customers;
    return customers.filter(
      (c) =>
        c.contactName.toLowerCase().includes(q) ||
        (c.contactPhone || '').toLowerCase().includes(q) ||
        (c.contactEmail || '').toLowerCase().includes(q)
    );
  }, [customerSearch, customers]);

  const handleInviteSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!inviteEmail.trim()) return;
    setIsInviting(true);
    try {
      const created = await staffApi.inviteStaff(shop.id, {
        email: inviteEmail.trim(),
        roleCode: inviteRole,
      });
      setInvitations((prev) => [created, ...prev]);
      setLastInviteToken(created.inviteToken || null);
      setInviteEmail('');
      toast.success(`Đã gửi lời mời tới ${created.email}`);
    } catch (err) {
      toast.error('Không thể gửi lời mời', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsInviting(false);
    }
  };

  const handleRevokeInvite = async (invId: string) => {
    try {
      await staffApi.revokeInvitation(shop.id, invId);
      setInvitations((prev) => prev.filter((i) => i.id !== invId));
      toast.success('Đã thu hồi lời mời');
    } catch (err) {
      toast.error('Không thể thu hồi lời mời', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  const handleToggleMemberStatus = async ({ reason }: { reason: string }) => {
    if (!memberToToggle) return;
    const nextStatus = memberToToggle.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
    try {
      const updated = await staffApi.updateMember(shop.id, memberToToggle.id, {
        status: nextStatus,
        reason,
      });
      setMembers((prev) => prev.map((m) => (m.id === updated.id ? updated : m)));
      toast.success(
        nextStatus === 'DISABLED' ? 'Đã vô hiệu hóa tài khoản nhân viên' : 'Đã kích hoạt lại nhân viên'
      );
      setMemberToToggle(null);
    } catch (err) {
      toast.error('Không thể cập nhật trạng thái nhân sự', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  const handleSwitchMemberRole = async (member: ShopMemberItem) => {
    const nextRole = member.roleCode === 'MANAGER' ? 'STAFF' : 'MANAGER';
    try {
      const updated = await staffApi.updateMember(shop.id, member.id, {
        roleCode: nextRole,
      });
      setMembers((prev) => prev.map((m) => (m.id === updated.id ? updated : m)));
      toast.success(`Đã chuyển vai trò sang ${ROLE_LABEL[nextRole] || nextRole}`);
    } catch (err) {
      toast.error('Không thể đổi vai trò nhân sự', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  const customerColumns: DataTableColumn<CustomerSummaryDto>[] = [
    {
      id: 'name',
      header: 'Khách hàng',
      isMobilePrimary: true,
      cell: (c) => (
        <div>
          <p className="text-xs font-semibold text-ink">{c.contactName}</p>
          {c.contactEmail && <p className="text-[11px] text-ink-muted">{c.contactEmail}</p>}
        </div>
      ),
    },
    {
      id: 'phone',
      header: 'Số điện thoại',
      cell: (c) => <span className="font-mono text-xs text-ink">{c.contactPhone || '—'}</span>,
    },
    {
      id: 'type',
      header: 'Phân loại',
      cell: (c) => (
        <div className="flex flex-wrap items-center gap-1.5">
          <Badge tone={c.userId ? 'info' : 'neutral'} size="sm">
            {c.userId ? 'Online' : 'Walk-in'}
          </Badge>
          {c.riskFlag && c.riskFlag !== 'NONE' && (
            <Badge
              tone={
                c.riskFlag === 'VIP'
                  ? 'success'
                  : c.riskFlag === 'BLACKLIST'
                    ? 'danger'
                    : 'warning'
              }
              size="sm"
            >
              {c.riskFlag}
            </Badge>
          )}
        </div>
      ),
    },
  ];

  const memberColumns: DataTableColumn<ShopMemberItem>[] = [
    {
      id: 'member',
      header: 'Nhân sự',
      isMobilePrimary: true,
      cell: (m) => (
        <div>
          <p className="text-xs font-semibold text-ink">{m.displayName || m.email}</p>
          <p className="text-[11px] text-ink-muted">{m.email}</p>
        </div>
      ),
    },
    {
      id: 'role',
      header: 'Vai trò (3 Role cố định)',
      cell: (m) => (
        <Badge tone={m.roleCode === 'OWNER' ? 'primary' : 'info'} size="sm">
          {ROLE_LABEL[m.roleCode] || m.roleCode}
        </Badge>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (m) => (
        <Badge tone={m.status === 'ACTIVE' ? 'success' : 'danger'} size="sm" withDot>
          {m.status === 'ACTIVE' ? 'Đang hoạt động' : 'Đã khóa'}
        </Badge>
      ),
    },
    {
      id: 'actions',
      header: '',
      align: 'right',
      cell: (m) =>
        m.roleCode !== 'OWNER' &&
        !(currentRole === 'SHOP_MANAGER' && m.roleCode === 'MANAGER') ? (
          <div className="inline-flex items-center gap-1.5">
            {currentRole === 'SHOP_OWNER' && (
              <Button
                variant="ghost"
                size="sm"
                onClick={() => handleSwitchMemberRole(m)}
              >
                {m.roleCode === 'MANAGER' ? 'Hạ xuống STAFF' : 'Nâng lên MANAGER'}
              </Button>
            )}
            <Button
              variant="outline"
              size="sm"
              onClick={() => setMemberToToggle(m)}
            >
              {m.status === 'ACTIVE' ? 'Ngưng quyền' : 'Mở lại'}
            </Button>
          </div>
        ) : null,
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title={canManageStaff ? 'Khách hàng & Nhân sự' : 'Danh bạ Khách hàng'}
        subtitle="Quản lý hồ sơ khách thuê tại cửa hàng và phân quyền nhân viên theo 3 vai trò cố định (OWNER / MANAGER / STAFF)."
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
              onClick={() => {
                loadCustomers();
                loadStaff();
              }}
            >
              Làm mới
            </Button>
            {canManageStaff && (
              <Button
                variant="primary"
                size="sm"
                leftIcon={<UserPlus className="w-4 h-4" />}
                onClick={() => {
                  setLastInviteToken(null);
                  setIsInviteOpen(true);
                }}
              >
                Mời nhân viên
              </Button>
            )}
          </div>
        }
      />

      {canManageStaff && (
        <Tabs
          activeId={activeTab}
          onChange={(id) => setActiveTab(id as 'customers' | 'staff')}
          items={[
            { id: 'customers', label: 'Khách hàng', count: customers.length },
            { id: 'staff', label: 'Nhân sự & Lời mời', count: members.length },
          ]}
        />
      )}

      {activeTab === 'customers' && (
        <div className="space-y-4">
          <FilterToolbar
            searchValue={customerSearch}
            onSearchChange={setCustomerSearch}
            searchPlaceholder="Tìm khách theo tên, SĐT hoặc email..."
          />
          <DataTable
            columns={customerColumns}
            data={filteredCustomers}
            getRowKey={(c) => c.id}
            isLoading={isLoadingCustomers}
            onRowClick={(c) => setSelectedCustomer(c)}
            emptyTitle="Chưa có hồ sơ khách hàng"
            emptyDescription="Hồ sơ khách tự động được tạo khi có đơn đặt thuê online hoặc Walk-in."
          />
        </div>
      )}

      {activeTab === 'staff' && canManageStaff && (
        <div className="space-y-6">
          <DataTable
            columns={memberColumns}
            data={members}
            getRowKey={(m) => m.id}
            isLoading={isLoadingStaff}
            emptyTitle="Chưa có nhân sự nào"
          />

          {invitations.length > 0 && (
            <div className="space-y-2.5">
              <h2 className="text-xs font-semibold uppercase tracking-wider text-ink-muted flex items-center gap-1.5">
                <Users className="w-4 h-4" />
                Lời mời đang chờ xác nhận ({invitations.length})
              </h2>
              <div className="border border-border-default rounded-xl divide-y divide-border-subtle bg-surface">
                {invitations.map((inv) => (
                  <div
                    key={inv.id}
                    className="p-3.5 flex flex-wrap items-center justify-between gap-3 text-xs"
                  >
                    <div>
                      <p className="font-semibold text-ink">{inv.email}</p>
                      <p className="text-[11px] text-ink-muted">
                        Vai trò: {ROLE_LABEL[inv.roleCode] || inv.roleCode} · Hết hạn:{' '}
                        {formatDateTimeVi(inv.expiresAt)}
                      </p>
                    </div>
                    <div className="flex items-center gap-2">
                      <Badge tone="warning" size="sm">
                        {inv.status}
                      </Badge>
                      {inv.status === 'PENDING' &&
                        !(currentRole === 'SHOP_MANAGER' && inv.roleCode === 'MANAGER') && (
                        <Button
                          variant="ghost"
                          size="sm"
                          leftIcon={<Trash2 className="w-3.5 h-3.5 text-status-danger" />}
                          onClick={() => handleRevokeInvite(inv.id)}
                        >
                          Thu hồi
                        </Button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

      {/* Customer Detail Drawer */}
      <Drawer
        isOpen={Boolean(selectedCustomer)}
        onClose={() => setSelectedCustomer(null)}
        size="lg"
        mobileSheet
        title={selectedCustomer?.contactName || 'Hồ sơ khách hàng'}
        description={selectedCustomer?.contactPhone || selectedCustomer?.contactEmail || ''}
      >
        <div className="space-y-5">
          <div className="p-4 rounded-xl border border-border-default bg-surface-subtle/40 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-ink">
                Thông tin CRM &amp; Số đo
              </h3>
              <Button variant="primary" size="sm" isLoading={isSavingCrm} onClick={handleSaveCrm}>
                Lưu hồ sơ CRM
              </Button>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <FormField label="Họ tên">
                <Input value={crmName} onChange={(e) => setCrmName(e.target.value)} />
              </FormField>
              <FormField label="Số điện thoại">
                <Input value={crmPhone} onChange={(e) => setCrmPhone(e.target.value)} />
              </FormField>
              <FormField label="Email">
                <Input value={crmEmail} onChange={(e) => setCrmEmail(e.target.value)} />
              </FormField>
              <FormField label="Phân loại rủi ro / VIP">
                <Select
                  value={crmRiskFlag}
                  onChange={(e) => setCrmRiskFlag(e.target.value)}
                  options={[
                    { value: 'NONE', label: 'Bình thường (NONE)' },
                    { value: 'VIP', label: 'Khách VIP' },
                    { value: 'WATCHLIST', label: 'Cần lưu ý (WATCHLIST)' },
                    { value: 'BLACKLIST', label: 'Hạn chế (BLACKLIST)' },
                  ]}
                />
              </FormField>
            </div>
            <FormField label="Số đo (JSON)">
              <Input
                value={crmMeasurements}
                onChange={(e) => setCrmMeasurements(e.target.value)}
                placeholder='{"bust": 86, "waist": 64}'
              />
            </FormField>
            <FormField label="Ghi chú nội bộ CRM">
              <Textarea
                rows={2}
                value={crmNotes}
                onChange={(e) => setCrmNotes(e.target.value)}
                placeholder="Sở thích, lưu ý khi thử đồ..."
              />
            </FormField>
          </div>

          <Tabs
            activeId={customerDrawerTab}
            onChange={(id) => setCustomerDrawerTab(id as 'rentals' | 'sales' | 'fittings')}
            items={[
              { id: 'rentals', label: 'Đơn Thuê', count: customerOrders.length },
              { id: 'sales', label: 'Đơn Mua', count: customerSaleOrders.length },
              { id: 'fittings', label: 'Lịch Thử', count: customerFittings.length },
            ]}
          />

          {customerDrawerTab === 'rentals' && (
            customerOrders.length === 0 ? (
              <p className="text-xs text-ink-muted">Chưa có đơn thuê nào.</p>
            ) : (
              <div className="space-y-2.5">
                {customerOrders.map((o) => {
                  const meta = RENTAL_STATUS_META[o.status];
                  return (
                    <div
                      key={o.id}
                      className="p-3 rounded-xl border border-border-default bg-surface-subtle/50 text-xs space-y-1"
                    >
                      <div className="flex items-center justify-between">
                        <strong className="font-mono text-primary">{o.publicCode}</strong>
                        <Badge tone={meta.tone} size="sm">
                          {meta.label}
                        </Badge>
                      </div>
                      <p className="text-ink-muted font-mono">
                        {formatDateTimeVi(o.pickupAt)} → {formatDateTimeVi(o.returnDueAt)}
                      </p>
                      <p className="font-mono font-semibold text-ink">
                        Tổng thuê: {formatVnd(o.rentalAmount)}
                      </p>
                    </div>
                  );
                })}
              </div>
            )
          )}

          {customerDrawerTab === 'sales' && (
            customerSaleOrders.length === 0 ? (
              <p className="text-xs text-ink-muted">Chưa có đơn mua hàng nào.</p>
            ) : (
              <div className="space-y-2.5">
                {customerSaleOrders.map((so) => {
                  const meta = SALE_STATUS_META[so.status] || { label: so.status, tone: 'neutral' as const };
                  return (
                    <div
                      key={so.id}
                      className="p-3 rounded-xl border border-border-default bg-surface-subtle/50 text-xs space-y-1"
                    >
                      <div className="flex items-center justify-between">
                        <strong className="font-mono text-primary">{so.publicCode}</strong>
                        <Badge tone={meta.tone} size="sm">
                          {meta.label}
                        </Badge>
                      </div>
                      <p className="text-ink-muted font-mono">{formatDateTimeVi(so.createdAt)}</p>
                      <p className="font-mono font-semibold text-ink">
                        Tổng đơn: {formatVnd(so.totalAmount)} ({so.paymentMethod})
                      </p>
                    </div>
                  );
                })}
              </div>
            )
          )}

          {customerDrawerTab === 'fittings' && (
            customerFittings.length === 0 ? (
              <p className="text-xs text-ink-muted">Chưa có lịch hẹn thử đồ nào.</p>
            ) : (
              <div className="space-y-2.5">
                {customerFittings.map((fit) => {
                  const meta = FITTING_STATUS_META[fit.status] || FITTING_STATUS_META.CONFIRMED;
                  return (
                    <div
                      key={fit.id}
                      className="p-3 rounded-xl border border-border-default bg-surface-subtle/50 text-xs space-y-1"
                    >
                      <div className="flex items-center justify-between">
                        <strong className="font-mono text-primary">
                          {formatDateTimeVi(fit.startsAt)}
                        </strong>
                        <Badge tone={meta.tone} size="sm">
                          {meta.label}
                        </Badge>
                      </div>
                      {fit.items.length > 0 && (
                        <p className="text-ink">
                          {fit.items.map((i) => i.productTitle).join(', ')}
                        </p>
                      )}
                      {fit.notes && <p className="text-ink-muted">{fit.notes}</p>}
                    </div>
                  );
                })}
              </div>
            )
          )}
        </div>
      </Drawer>

      {/* Invite Staff Dialog */}
      <Dialog
        isOpen={isInviteOpen}
        onClose={() => setIsInviteOpen(false)}
        title="Mời nhân sự mới vào cửa hàng"
        description="Hệ thống sử dụng 3 vai trò cố định: Chủ shop (OWNER), Quản lý (MANAGER) và Nhân viên (STAFF)."
        footer={
          <>
            <Button variant="ghost" size="sm" onClick={() => setIsInviteOpen(false)}>
              Đóng
            </Button>
            <Button
              type="submit"
              form="invite-staff-form"
              variant="primary"
              size="sm"
              isLoading={isInviting}
            >
              Gửi lời mời
            </Button>
          </>
        }
      >
        <form id="invite-staff-form" onSubmit={handleInviteSubmit} className="space-y-4">
          <FormField label="Email nhân sự" required>
            <Input
              type="email"
              value={inviteEmail}
              onChange={(e) => setInviteEmail(e.target.value)}
              placeholder="nhanvien@example.com"
              required
            />
          </FormField>
          <FormField label="Vai trò" required>
            <Select
              value={inviteRole}
              onChange={(e) => setInviteRole(e.target.value as 'MANAGER' | 'STAFF')}
              options={[
                { value: 'STAFF', label: 'Nhân viên quầy (STAFF)' },
                ...(currentRole === 'SHOP_OWNER'
                  ? [{ value: 'MANAGER', label: 'Quản lý cửa hàng (MANAGER)' }]
                  : []),
              ]}
            />
          </FormField>

          {lastInviteToken && (
            <div className="p-3 rounded-lg bg-status-success-soft border border-status-success-border text-xs space-y-1.5">
              <p className="font-semibold text-status-success-text">
                Liên kết lời mời (gửi cho nhân sự để kích hoạt):
              </p>
              <div className="flex items-center justify-between gap-2">
                <code className="font-mono text-[11px] break-all">
                  {`${window.location.origin}/invitations/accept?token=${lastInviteToken}`}
                </code>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  leftIcon={<Copy className="w-3.5 h-3.5" />}
                  onClick={() => {
                    const inviteUrl = `${window.location.origin}/invitations/accept?token=${lastInviteToken}`;
                    navigator.clipboard?.writeText(inviteUrl);
                    toast.success('Đã sao chép liên kết lời mời');
                  }}
                >
                  Copy
                </Button>
              </div>
            </div>
          )}
        </form>
      </Dialog>

      <AuditConfirmDialog
        isOpen={Boolean(memberToToggle)}
        onClose={() => setMemberToToggle(null)}
        onConfirm={handleToggleMemberStatus}
        variant={memberToToggle?.status === 'ACTIVE' ? 'danger' : 'primary'}
        title={
          memberToToggle?.status === 'ACTIVE'
            ? `Ngưng quyền truy cập của ${memberToToggle?.displayName || memberToToggle?.email}?`
            : `Kích hoạt lại tài khoản ${memberToToggle?.displayName || memberToToggle?.email}?`
        }
        description="Thay đổi trạng thái nhân sự có hiệu lực ngay với tất cả các thao tác trong cửa hàng."
        confirmLabel="Xác nhận"
        minReasonLength={3}
      />
    </div>
  );
};
