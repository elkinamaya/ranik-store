/// <reference types="vite/client" />

import type { RanikBridge } from './api/contracts';

declare global {
  interface Window {
    ranik: RanikBridge;
  };
}

export {};
