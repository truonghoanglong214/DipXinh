import React from 'react';
import {
  PopoverMenu,
  type PopoverMenuItem,
  type PopoverMenuProps,
} from './PopoverMenu';

export type DropdownMenuItem = PopoverMenuItem;

export interface DropdownMenuProps {
  trigger: React.ReactNode;
  items: DropdownMenuItem[];
  align?: 'left' | 'right';
  label?: string;
  className?: string;
}

/**
 * Backward-compatible alias backed by top-layer `<PopoverMenu>`.
 * Eliminates nested `<button>` inside `<div role="button">` and prevents clipping in scrollable tables.
 */
export const DropdownMenu: React.FC<DropdownMenuProps> = ({
  trigger,
  items,
  align = 'right',
  label,
  className,
}) => {
  const safeTrigger: PopoverMenuProps['trigger'] = React.isValidElement<Record<string, unknown>>(
    trigger
  )
    ? trigger
    : ({ toggle, ref, 'aria-haspopup': hasPopup, 'aria-expanded': expanded, 'aria-controls': controls }) => (
        <button
          ref={ref}
          type="button"
          onClick={toggle}
          aria-haspopup={hasPopup}
          aria-expanded={expanded}
          aria-controls={controls}
          className="inline-flex items-center cursor-pointer"
        >
          {trigger}
        </button>
      );

  return (
    <PopoverMenu
      trigger={safeTrigger}
      items={items}
      align={align}
      label={label}
      className={className}
    />
  );
};
