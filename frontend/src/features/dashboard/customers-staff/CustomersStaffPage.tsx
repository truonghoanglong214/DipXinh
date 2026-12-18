import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useOutletContext, useSearchParams } from 'react-router-dom';
import { Copy, RefreshCw, Trash2, UserPlus, Users } from 'lucide-react';
import {
  bookingApi,
  RENTAL_STATUS_META,
  type CustomerSummaryDto,
  type RentalOrderDto,
} from '@/domains/rental';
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
  const [customerOrders, setCustomerOrders] = useState<RentalOrderDto[]>([]);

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
    if (!selectedCustomer) return;
    bookingApi
      .listOrders(shop.id, {
        search: selectedCustomer.contactPhone || selectedCustomer.contactName,
      })
      .then(setCustomerOrders)
      .catch(() => setCustomerOrders([]));
  }, [selectedCustomer, shop.id]);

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
      header: 'Kênh',
      cell: (c) => (
        <Badge tone={c.userId ? 'info' : 'neutral'} size="sm">
          {c.userId ? 'Tài khoản Online' : 'Khách Walk-in'}
        </Badge>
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
        m.roleCode !== 'OWNER' ? (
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
                      {inv.status === 'PENDING' && (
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
        size="md"
        mobileSheet
        title={selectedCustomer?.contactName || 'Hồ sơ khách hàng'}
        description={selectedCustomer?.contactPhone || selectedCustomer?.contactEmail || ''}
      >
        <div className="space-y-4">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
            Lịch sử đơn thuê tại cửa hàng ({customerOrders.length})
          </h3>
          {customerOrders.length === 0 ? (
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
