import React from 'react';
import { Link, useOutletContext } from 'react-router-dom';
import { Calendar, Clock, MapPin, Phone, ShieldCheck, Sparkles, Truck } from 'lucide-react';
import type { Shop } from '@/domains/tenant';
import { formatVnd } from '@/shared/utils';
import { Button, Card, CardContent } from '@/shared/ui';

export const StorefrontAboutPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 sm:py-12 space-y-6">
      <div className="space-y-2">
        <span className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary">
          Về thương hiệu
        </span>
        <h1 className="font-display text-3xl sm:text-4xl font-bold text-ink">{shop.name}</h1>
        <p className="text-sm text-ink-muted leading-relaxed max-w-2xl">
          {shop.description ||
            'Showroom cho thuê và bán trang phục thiết kế cao cấp — chuẩn mực từng đường kim, minh bạch từng lịch hẹn và tiền cọc.'}
        </p>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <Card>
          <CardContent className="p-5 space-y-3">
            <h2 className="text-sm font-semibold text-ink">Thông tin liên hệ & Showroom</h2>
            <div className="space-y-2 text-xs text-ink-muted">
              <p className="flex items-start gap-2">
                <MapPin className="w-4 h-4 text-primary shrink-0 mt-0.5" />
                <span>{shop.address || 'Chưa cập nhật địa chỉ showroom'}</span>
              </p>
              <p className="flex items-center gap-2">
                <Phone className="w-4 h-4 text-primary shrink-0" />
                {shop.phone ? (
                  <a href={`tel:${shop.phone}`} className="font-medium text-ink hover:underline">
                    {shop.phone}
                  </a>
                ) : (
                  <span>Chưa cập nhật số điện thoại</span>
                )}
              </p>
              {(shop.openTime || shop.closeTime) && (
                <p className="flex items-center gap-2">
                  <Clock className="w-4 h-4 text-primary shrink-0" />
                  <span>
                    Giờ mở cửa: <strong className="text-ink">{shop.openTime || '09:00'} – {shop.closeTime || '21:00'}</strong>
                  </span>
                </p>
              )}
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5 space-y-3">
            <h2 className="text-sm font-semibold text-ink">Cam kết vận hành</h2>
            <ul className="space-y-2 text-xs text-ink-muted">
              <li className="flex items-start gap-2">
                <Sparkles className="w-4 h-4 text-primary shrink-0 mt-0.5" />
                <span>Trang phục được hấp sấy, vệ sinh kỹ lưỡng giữa các lượt thuê.</span>
              </li>
              <li className="flex items-start gap-2">
                <ShieldCheck className="w-4 h-4 text-primary shrink-0 mt-0.5" />
                <span>
                  Cọc giữ chỗ 30%, ân hạn trả muộn {shop.lateReturnGraceMinutes ?? 60} phút &amp; hoàn cọc 1 bước minh bạch khi trả đồ.
                </span>
              </li>
              <li className="flex items-start gap-2">
                <Truck className="w-4 h-4 text-primary shrink-0 mt-0.5" />
                <span>
                  {shop.shippingFee && shop.shippingFee > 0
                    ? `Phí giao hàng tiêu chuẩn ${formatVnd(shop.shippingFee)}${
                        shop.freeShippingThreshold && shop.freeShippingThreshold > 0
                          ? ` (miễn phí cho đơn từ ${formatVnd(shop.freeShippingThreshold)})`
                          : ''
                      }.`
                    : 'Hỗ trợ nhận trực tiếp tại showroom hoặc giao tận nơi theo thỏa thuận.'}
                </span>
              </li>
            </ul>
          </CardContent>
        </Card>
      </div>

      <div className="flex flex-wrap gap-3">
        <Link to={`/shop/${shop.slug}/products`}>
          <Button variant="primary" size="md">
            Xem bộ sưu tập
          </Button>
        </Link>
        <Link to={`/shop/${shop.slug}/fitting`}>
          <Button variant="outline" size="md" leftIcon={<Calendar className="w-4 h-4" />}>
            Đặt lịch hẹn thử đồ
          </Button>
        </Link>
      </div>
    </div>
  );
};
