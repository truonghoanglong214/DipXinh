import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight, Loader2, MapPin, Plus, ShieldCheck, Store } from 'lucide-react';
import { useAuth } from '@/domains/auth';
import { demoStore } from '@/devtools/demo-store';
import { CreateShopDialog } from '@/features/dashboard/customers-staff/CreateShopDialog';
import {
  Badge,
  Button,
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@/shared/ui';

export const ShopSelectorPage: React.FC = () => {
  const navigate = useNavigate();
  const { user, switchShop, refreshShops } = useAuth();
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [shops, setShops] = useState(() => demoStore.getState().shops);
  const [isLoading, setIsLoading] = useState(false);

  useEffect(() => {
    const handleUpdate = () => {
      setShops([...demoStore.getState().shops]);
    };
    window.addEventListener('dipxinh_store_updated', handleUpdate);

    setIsLoading(true);
    refreshShops()
      .catch(() => {})
      .finally(() => setIsLoading(false));

    return () => window.removeEventListener('dipxinh_store_updated', handleUpdate);
  }, [refreshShops]);

  const handleSelect = (slug: string) => {
    switchShop(slug);
    navigate(`/dashboard/${slug}`);
  };

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans flex flex-col justify-center items-center p-6">
      <div className="w-full max-w-3xl space-y-8">
        <div className="text-center space-y-3">
          <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-primary-soft border border-primary-border text-primary text-xs font-semibold">
            <Store className="w-3.5 h-3.5" />
            Không gian làm việc đa cửa hàng
          </div>
          <h1 className="text-2xl sm:text-3xl font-semibold text-ink tracking-tight">
            Chọn cửa hàng để quản trị
          </h1>
          <p className="text-sm text-ink-muted max-w-md mx-auto leading-relaxed">
            Xin chào <strong className="text-ink">{user?.displayName || 'Chủ cửa hàng'}</strong>, chọn cửa hàng bạn muốn vận hành hoặc{' '}
            <Link to="/account/security" className="text-primary font-medium hover:underline">
              quản lý phiên đăng nhập
            </Link>
            .
          </p>
        </div>

        {isLoading && shops.length === 0 ? (
          <div className="flex flex-col items-center justify-center p-12 text-ink-muted">
            <Loader2 className="w-8 h-8 animate-spin text-primary mb-3" />
            <p className="text-sm">Đang tải danh sách cửa hàng...</p>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
            {shops.map((shop) => (
              <Card
                key={shop.id}
                className="group hover:border-primary/50 hover:shadow-popover transition-all duration-200 cursor-pointer flex flex-col justify-between"
                onClick={() => handleSelect(shop.slug)}
              >
                <CardHeader className="p-5">
                  <div className="flex items-start justify-between gap-3 mb-2">
                    <div
                      className="w-11 h-11 rounded-xl flex items-center justify-center text-white font-semibold text-base shrink-0 shadow-card"
                      style={{ backgroundColor: shop.accentColor || '#713F4B' }}
                    >
                      {shop.name.charAt(0)}
                    </div>
                    <Badge tone="success" size="sm" withDot>
                      {shop.plan}
                    </Badge>
                  </div>
                  <CardTitle className="text-base group-hover:text-primary transition-colors">
                    {shop.name}
                  </CardTitle>
                  <CardDescription className="flex items-center gap-1.5 pt-1">
                    <MapPin className="w-3.5 h-3.5 text-ink-muted shrink-0" />
                    <span className="truncate">{shop.address || 'TP. Hồ Chí Minh, Việt Nam'}</span>
                  </CardDescription>
                </CardHeader>

                <CardContent className="p-5 pt-3 border-t border-border-subtle flex items-center justify-between gap-2">
                  <span className="text-xs font-mono text-ink-muted truncate">
                    /shop/{shop.slug}
                  </span>
                  <Button
                    size="sm"
                    variant="primary"
                    rightIcon={<ArrowRight className="w-3.5 h-3.5" />}
                    onClick={(e) => {
                      e.stopPropagation();
                      handleSelect(shop.slug);
                    }}
                  >
                    Vào Quản Lý
                  </Button>
                </CardContent>
              </Card>
            ))}

            <button
              type="button"
              onClick={() => setIsCreateOpen(true)}
              className="border-2 border-dashed border-border-default hover:border-primary/60 rounded-xl p-6 flex flex-col items-center justify-center text-center space-y-3 cursor-pointer hover:bg-surface-subtle transition-all duration-200 group min-h-[190px]"
            >
              <div className="w-11 h-11 rounded-full bg-surface border border-border-default flex items-center justify-center text-ink-muted group-hover:text-primary transition-colors">
                <Plus className="w-5 h-5" />
              </div>
              <div>
                <span className="block font-semibold text-ink group-hover:text-primary text-sm">
                  Mở thêm cửa hàng mới
                </span>
                <span className="block text-xs text-ink-muted mt-1">
                  Tạo chi nhánh hoặc thương hiệu mới (Trial 14 ngày)
                </span>
              </div>
            </button>
          </div>
        )}

        <div className="flex items-center justify-center gap-2 text-xs text-ink-subtle">
          <ShieldCheck className="w-3.5 h-3.5 text-primary" />
          <span>Dữ liệu và màu nhận diện của mỗi cửa hàng được cách ly hoàn toàn.</span>
        </div>
      </div>

      <CreateShopDialog
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
        onSuccess={(created) => {
          setIsCreateOpen(false);
          handleSelect(created.slug);
        }}
      />
    </main>
  );
};
