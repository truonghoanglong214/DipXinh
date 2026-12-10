// Compatibility re-export shim during rolling migration (RD-04 -> RD-16).
// New domain modules should fall back via `@/devtools/demo-store` (never directly from `features/*`).
export * from '@/devtools/demo-store';
