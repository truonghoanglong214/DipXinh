import React, { useState } from 'react';
import { ImagePlus, Loader2, X } from 'lucide-react';
import {
  TICKET_CATEGORY_LABELS,
  TICKET_PRIORITY_LABELS,
  ticketApi,
  type SupportTicketDetailDto,
  type TicketCategory,
  type TicketPriority,
} from '@/domains/support';
import { Button, Dialog, FormField, Input, Select, Textarea, useToast } from '@/shared/ui';

export interface CreateTicketDialogProps {
  isOpen: boolean;
  onClose: () => void;
  shopId: string;
  onCreated: (ticket: SupportTicketDetailDto) => void;
}

export const CreateTicketDialog: React.FC<CreateTicketDialogProps> = ({
  isOpen,
  onClose,
  shopId,
  onCreated,
}) => {
  const { toast } = useToast();
  const [category, setCategory] = useState<TicketCategory>('BUG_SYSTEM');
  const [priority, setPriority] = useState<TicketPriority>('MEDIUM');
  const [subject, setSubject] = useState('');
  const [description, setDescription] = useState('');
  const [pageUrl, setPageUrl] = useState(() =>
    typeof window !== 'undefined' ? window.location.pathname : ''
  );
  const [attachments, setAttachments] = useState<string[]>([]);
  const [isUploading, setIsUploading] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    if (attachments.length >= 3) {
      toast.warning('Tối đa 3 ảnh chụp màn hình');
      return;
    }
    setIsUploading(true);
    try {
      const uploaded = await ticketApi.uploadMedia(shopId, file);
      setAttachments((prev) => [...prev, uploaded.url]);
    } catch (err) {
      toast.error('Tải ảnh thất bại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsUploading(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!subject.trim() || !description.trim()) {
      toast.warning('Vui lòng nhập tiêu đề và mô tả chi tiết');
      return;
    }
    setIsSubmitting(true);
    try {
      const created = await ticketApi.createShopTicket(shopId, {
        category,
        priority,
        subject: subject.trim(),
        description: description.trim(),
        pageUrl: pageUrl.trim() || undefined,
        attachments,
      });
      toast.success('Đã gửi yêu cầu hỗ trợ', {
        description: `Mã ticket: ${created.ticketCode}`,
      });
      setSubject('');
      setDescription('');
      setAttachments([]);
      onCreated(created);
      onClose();
    } catch (err) {
      toast.error('Không thể gửi yêu cầu hỗ trợ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Dialog
      isOpen={isOpen}
      onClose={onClose}
      title="Gửi yêu cầu hỗ trợ / Báo lỗi"
      description="Đội ngũ DịpXinh tiếp nhận trực tiếp. Bạn có thể đính kèm tối đa 3 ảnh chụp màn hình."
      maxWidth="lg"
      footer={
        <div className="flex items-center justify-end gap-2 w-full">
          <Button variant="outline" onClick={onClose} disabled={isSubmitting}>
            Hủy
          </Button>
          <Button
            variant="primary"
            type="submit"
            form="create-support-ticket-form"
            isLoading={isSubmitting}
          >
            Gửi yêu cầu
          </Button>
        </div>
      }
    >
      <form id="create-support-ticket-form" onSubmit={handleSubmit} className="space-y-4">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FormField label="Danh mục" required>
            <Select
              value={category}
              onChange={(e) => setCategory(e.target.value as TicketCategory)}
              options={(Object.keys(TICKET_CATEGORY_LABELS) as TicketCategory[]).map((k) => ({
                value: k,
                label: TICKET_CATEGORY_LABELS[k],
              }))}
            />
          </FormField>

          <FormField label="Mức độ ưu tiên" required>
            <Select
              value={priority}
              onChange={(e) => setPriority(e.target.value as TicketPriority)}
              options={(Object.keys(TICKET_PRIORITY_LABELS) as TicketPriority[]).map((k) => ({
                value: k,
                label: TICKET_PRIORITY_LABELS[k],
              }))}
            />
          </FormField>
        </div>

        <FormField label="Tiêu đề ngắn gọn" required>
          <Input
            value={subject}
            onChange={(e) => setSubject(e.target.value)}
            maxLength={200}
            placeholder="Ví dụ: Không xác nhận được chuyển khoản đơn thuê DH-102"
          />
        </FormField>

        <FormField label="Mô tả chi tiết" required>
          <Textarea
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            rows={4}
            placeholder="Ghi rõ các bước thao tác, mã đơn (nếu có) và lỗi hiển thị..."
          />
        </FormField>

        <FormField label="Đường dẫn trang phát sinh">
          <Input
            value={pageUrl}
            onChange={(e) => setPageUrl(e.target.value)}
            placeholder="/dashboard/..."
            className="font-mono text-xs"
          />
        </FormField>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-ink">
              Ảnh chụp màn hình ({attachments.length}/3)
            </span>
            <label className="inline-flex items-center gap-1.5 text-xs font-medium text-primary hover:underline cursor-pointer">
              {isUploading ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <ImagePlus className="w-3.5 h-3.5" />
              )}
              <span>{isUploading ? 'Đang tải...' : 'Thêm ảnh (JPEG/PNG/WebP)'}</span>
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp"
                onChange={handleUpload}
                disabled={isUploading || attachments.length >= 3}
                className="sr-only"
              />
            </label>
          </div>
          {attachments.length > 0 && (
            <div className="flex flex-wrap gap-2">
              {attachments.map((url) => (
                <div
                  key={url}
                  className="relative w-20 h-20 rounded-lg border border-border-default overflow-hidden bg-surface-subtle"
                >
                  <img src={url} alt="Ảnh đính kèm" className="w-full h-full object-cover" />
                  <button
                    type="button"
                    aria-label="Xóa ảnh đính kèm"
                    onClick={() => setAttachments((prev) => prev.filter((item) => item !== url))}
                    className="absolute top-1 right-1 p-0.5 rounded-full bg-ink/75 text-white hover:bg-ink cursor-pointer"
                  >
                    <X className="w-3 h-3" />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      </form>
    </Dialog>
  );
};
