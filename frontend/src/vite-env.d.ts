/// <reference types="vite/client" />

interface DesktopPingResult {
  ok: boolean;
  message: string;
}

interface Window {
  ranik: {
    ping(): Promise<DesktopPingResult>;
  };
}
