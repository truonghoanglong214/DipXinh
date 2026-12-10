import React, { useCallback, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { cn } from '@/shared/utils';

export interface PopoverMenuItem {
  id: string;
  label: string;
  icon?: React.ReactNode;
  onClick?: () => void;
  disabled?: boolean;
  destructive?: boolean;
  isDivider?: boolean;
}

export interface PopoverMenuTriggerRenderProps {
  open: boolean;
  toggle: () => void;
  ref: React.RefCallback<HTMLElement>;
  'aria-haspopup': 'menu';
  'aria-expanded': boolean;
  'aria-controls': string;
}

export interface PopoverMenuProps {
  trigger:
    | React.ReactElement<Record<string, unknown>>
    | ((props: PopoverMenuTriggerRenderProps) => React.ReactNode);
  items: PopoverMenuItem[];
  align?: 'left' | 'right';
  label?: string;
  className?: string;
}

interface Coordinates {
  top: number;
  left: number;
}

function supportsNativePopover(el: HTMLElement | null): boolean {
  return Boolean(el && typeof (el as HTMLElement & { showPopover?: () => void }).showPopover === 'function');
}

function assignRef<T>(ref: React.Ref<T> | undefined, value: T | null) {
  if (!ref) return;
  if (typeof ref === 'function') {
    ref(value);
  } else if (typeof ref === 'object' && 'current' in ref) {
    (ref as React.MutableRefObject<T | null>).current = value;
  }
}

/**
 * Top-layer viewport-aware action menu built on the HTML Popover API (`popover="auto"`),
 * with an automatic portal fallback for older browsers.
 * Never clips inside `overflow-x-auto` tables and never nests interactive buttons.
 */
export const PopoverMenu: React.FC<PopoverMenuProps> = ({
  trigger,
  items,
  align = 'right',
  label,
  className,
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const [coords, setCoords] = useState<Coordinates>({ top: -9999, left: -9999 });
  const triggerElRef = useRef<HTMLElement | null>(null);
  const menuRef = useRef<HTMLDivElement | null>(null);
  const shouldFocusFirstRef = useRef(false);
  const menuId = useId();

  const setTriggerNode = useCallback((node: HTMLElement | null) => {
    triggerElRef.current = node;
  }, []);

  const updatePosition = useCallback(() => {
    const triggerEl = triggerElRef.current;
    const menuEl = menuRef.current;
    if (!triggerEl || !menuEl) return;

    const triggerRect = triggerEl.getBoundingClientRect();
    const menuRect = menuEl.getBoundingClientRect();
    const gap = 6;
    const margin = 12;

    const spaceBelow = window.innerHeight - triggerRect.bottom;
    const spaceAbove = triggerRect.top;
    const openAbove = spaceBelow < menuRect.height + gap + margin && spaceAbove > spaceBelow;

    const rawTop = openAbove ? triggerRect.top - menuRect.height - gap : triggerRect.bottom + gap;
    const clampedTop = Math.max(margin, Math.min(rawTop, window.innerHeight - menuRect.height - margin));

    const rawLeft = align === 'right' ? triggerRect.right - menuRect.width : triggerRect.left;
    const clampedLeft = Math.max(margin, Math.min(rawLeft, window.innerWidth - menuRect.width - margin));

    setCoords({ top: clampedTop, left: clampedLeft });
  }, [align]);

  const closeMenu = useCallback((returnFocus = false) => {
    const menuEl = menuRef.current;
    if (menuEl && supportsNativePopover(menuEl)) {
      try {
        if (menuEl.matches(':popover-open')) {
          (menuEl as HTMLElement & { hidePopover: () => void }).hidePopover();
        }
      } catch {
        // Ignore if already hidden
      }
    }
    setIsOpen(false);
    if (returnFocus) {
      triggerElRef.current?.focus();
    }
  }, []);

  const toggleMenu = useCallback(() => {
    setIsOpen((prev) => {
      if (prev) {
        const menuEl = menuRef.current;
        if (menuEl && supportsNativePopover(menuEl)) {
          try {
            if (menuEl.matches(':popover-open')) {
              (menuEl as HTMLElement & { hidePopover: () => void }).hidePopover();
            }
          } catch {
            // Ignore if already hidden
          }
        }
        return false;
      }
      return true;
    });
  }, []);

  // Synchronize native top-layer popover + compute viewport coordinates
  useLayoutEffect(() => {
    const menuEl = menuRef.current;
    if (!isOpen || !menuEl) return;

    if (supportsNativePopover(menuEl)) {
      try {
        if (!menuEl.matches(':popover-open')) {
          (menuEl as HTMLElement & { showPopover: () => void }).showPopover();
        }
      } catch {
        // Fallback to fixed positioning
      }
    }

    updatePosition();

    if (shouldFocusFirstRef.current) {
      shouldFocusFirstRef.current = false;
      const firstItem = menuEl.querySelector<HTMLButtonElement>('[role="menuitem"]:not(:disabled)');
      firstItem?.focus();
    }
  }, [isOpen, updatePosition]);

  // Listen for native light-dismiss (`toggle` event), scroll, resize, and fallback click-outside
  useEffect(() => {
    if (!isOpen) return;
    const menuEl = menuRef.current;
    const usingNative = supportsNativePopover(menuEl);

    const handleToggle = (event: Event) => {
      const toggleEvent = event as Event & { newState?: 'open' | 'closed' };
      if (toggleEvent.newState === 'closed') {
        setIsOpen(false);
      }
    };

    const handleResize = () => updatePosition();
    const handleScroll = (event: Event) => {
      if (menuEl && event.target instanceof Node && menuEl.contains(event.target)) {
        return;
      }
      closeMenu(false);
    };

    const handlePointerDown = (event: MouseEvent) => {
      if (usingNative) return;
      const target = event.target as Node;
      if (
        menuEl &&
        !menuEl.contains(target) &&
        triggerElRef.current &&
        !triggerElRef.current.contains(target)
      ) {
        closeMenu(false);
      }
    };

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        closeMenu(true);
      }
    };

    menuEl?.addEventListener('toggle', handleToggle);
    window.addEventListener('resize', handleResize);
    window.addEventListener('scroll', handleScroll, true);
    document.addEventListener('mousedown', handlePointerDown);
    document.addEventListener('keydown', handleKeyDown);

    return () => {
      menuEl?.removeEventListener('toggle', handleToggle);
      window.removeEventListener('resize', handleResize);
      window.removeEventListener('scroll', handleScroll, true);
      document.removeEventListener('mousedown', handlePointerDown);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen, closeMenu, updatePosition]);

  const handleMenuKeyDown = (event: React.KeyboardEvent<HTMLDivElement>) => {
    const menuEl = menuRef.current;
    if (!menuEl) return;
    const enabledItems = Array.from(
      menuEl.querySelectorAll<HTMLButtonElement>('[role="menuitem"]:not(:disabled)')
    );
    if (enabledItems.length === 0) return;

    const currentIndex = enabledItems.indexOf(document.activeElement as HTMLButtonElement);

    if (event.key === 'ArrowDown') {
      event.preventDefault();
      enabledItems[(currentIndex + 1) % enabledItems.length]?.focus();
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      enabledItems[(currentIndex - 1 + enabledItems.length) % enabledItems.length]?.focus();
    } else if (event.key === 'Home') {
      event.preventDefault();
      enabledItems[0]?.focus();
    } else if (event.key === 'End') {
      event.preventDefault();
      enabledItems[enabledItems.length - 1]?.focus();
    } else if (event.key === 'Tab') {
      closeMenu(false);
    }
  };

  const renderTrigger = () => {
    if (typeof trigger === 'function') {
      return trigger({
        open: isOpen,
        toggle: toggleMenu,
        ref: setTriggerNode,
        'aria-haspopup': 'menu',
        'aria-expanded': isOpen,
        'aria-controls': menuId,
      });
    }

    if (React.isValidElement<Record<string, unknown>>(trigger)) {
      const existingOnClick = trigger.props.onClick as
        | ((e: React.MouseEvent<HTMLElement>) => void)
        | undefined;
      const existingOnKeyDown = trigger.props.onKeyDown as
        | ((e: React.KeyboardEvent<HTMLElement>) => void)
        | undefined;
      const existingRef = (trigger as unknown as { ref?: React.Ref<HTMLElement> }).ref;

      return React.cloneElement(trigger, {
        ref: (node: HTMLElement | null) => {
          setTriggerNode(node);
          assignRef(existingRef, node);
        },
        'aria-haspopup': 'menu',
        'aria-expanded': isOpen,
        'aria-controls': menuId,
        onClick: (event: React.MouseEvent<HTMLElement>) => {
          existingOnClick?.(event);
          if (!event.defaultPrevented) {
            toggleMenu();
          }
        },
        onKeyDown: (event: React.KeyboardEvent<HTMLElement>) => {
          existingOnKeyDown?.(event);
          if (!event.defaultPrevented && (event.key === 'ArrowDown' || event.key === 'ArrowUp')) {
            event.preventDefault();
            shouldFocusFirstRef.current = true;
            setIsOpen(true);
          }
        },
      });
    }

    return (
      <button
        ref={setTriggerNode}
        type="button"
        aria-haspopup="menu"
        aria-expanded={isOpen}
        aria-controls={menuId}
        onClick={toggleMenu}
        className="inline-flex items-center cursor-pointer"
      >
        {trigger}
      </button>
    );
  };

  const hasNativePopover =
    typeof HTMLElement !== 'undefined' &&
    typeof (HTMLElement.prototype as HTMLElement & { showPopover?: () => void }).showPopover ===
      'function';

  const menuPanel = isOpen ? (
    <div
      ref={menuRef}
      id={menuId}
      popover={hasNativePopover ? 'auto' : undefined}
      role="menu"
      aria-label={label}
      aria-orientation="vertical"
      onKeyDown={handleMenuKeyDown}
      style={{
        position: 'fixed',
        top: `${coords.top}px`,
        left: `${coords.left}px`,
      }}
      className={cn(
        'dx-popover z-50 w-56 rounded-lg border border-border-default bg-surface py-1 shadow-popover dx-scale-in',
        className
      )}
    >
      {items.map((item) => {
        if (item.isDivider) {
          return <div key={item.id} role="separator" className="my-1 border-t border-border-subtle" />;
        }

        return (
          <button
            key={item.id}
            type="button"
            role="menuitem"
            disabled={item.disabled}
            onClick={() => {
              closeMenu(false);
              item.onClick?.();
            }}
            className={cn(
              'flex w-full items-center gap-2.5 px-3.5 py-2 text-xs font-medium transition-colors text-left cursor-pointer',
              'focus-visible:outline-hidden focus-visible:bg-surface-subtle',
              item.destructive
                ? 'text-status-danger-text hover:bg-status-danger-soft focus-visible:bg-status-danger-soft'
                : 'text-ink hover:bg-surface-subtle',
              item.disabled && 'opacity-40 cursor-not-allowed pointer-events-none'
            )}
          >
            {item.icon && <span className="w-4 h-4 shrink-0 text-current flex items-center justify-center">{item.icon}</span>}
            <span className="flex-1 truncate">{item.label}</span>
          </button>
        );
      })}
    </div>
  ) : null;

  return (
    <>
      {renderTrigger()}
      {menuPanel && !hasNativePopover && typeof document !== 'undefined'
        ? createPortal(menuPanel, document.body)
        : menuPanel}
    </>
  );
};
