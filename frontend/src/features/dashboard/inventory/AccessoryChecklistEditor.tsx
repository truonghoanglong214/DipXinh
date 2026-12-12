import React, { useState } from 'react';
import { Plus, Trash2 } from 'lucide-react';
import type { AccessoryTemplate } from '@/domains/catalog';
import { Button, Input } from '@/shared/ui';

export interface AccessoryChecklistEditorProps {
  value: AccessoryTemplate[];
  onChange: (next: AccessoryTemplate[]) => void;
}

export const AccessoryChecklistEditor: React.FC<AccessoryChecklistEditorProps> = ({
  value,
  onChange,
}) => {
  const [nameInput, setNameInput] = useState('');
  const [qtyInput, setQtyInput] = useState(1);

  const handleAdd = () => {
    const trimmed = nameInput.trim();
    if (!trimmed) return;
    onChange([...value, { name: trimmed, qty: Math.max(1, qtyInput) }]);
    setNameInput('');
    setQtyInput(1);
  };

  return (
    <div className="space-y-2.5">
      <div className="flex items-end gap-2">
        <div className="flex-1">
          <Input
            aria-label="Tên phụ kiện đi kèm"
            value={nameInput}
            onChange={(e) => setNameInput(e.target.value)}
            placeholder="VD: Quần lụa trắng, Mấn đội đầu, Đai lưng..."
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                e.preventDefault();
                handleAdd();
              }
            }}
          />
        </div>
        <div className="w-20">
          <Input
            type="number"
            min={1}
            aria-label="Số lượng phụ kiện"
            value={qtyInput}
            onChange={(e) => setQtyInput(Math.max(1, Number(e.target.value) || 1))}
          />
        </div>
        <Button
          type="button"
          variant="outline"
          size="md"
          leftIcon={<Plus className="w-3.5 h-3.5" />}
          onClick={handleAdd}
        >
          Thêm
        </Button>
      </div>

      {value.length > 0 && (
        <ul className="divide-y divide-border-subtle rounded-lg border border-border-default bg-surface-subtle/40">
          {value.map((item, idx) => (
            <li
              key={`${item.name}-${idx}`}
              className="flex items-center justify-between gap-3 px-3 py-2 text-xs"
            >
              <span className="text-ink font-medium">
                {item.name} <span className="font-mono text-ink-muted">× {item.qty}</span>
              </span>
              <button
                type="button"
                aria-label={`Xóa ${item.name}`}
                onClick={() => onChange(value.filter((_, i) => i !== idx))}
                className="text-ink-muted hover:text-status-danger cursor-pointer p-1"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
};
