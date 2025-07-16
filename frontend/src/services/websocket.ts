/**
 * WebSocket Manager for real-time market data and user updates.
 *
 * Features:
 * - Auto-reconnection with exponential backoff
 * - Subscription management
 * - Heartbeat/ping-pong
 * - Channel multiplexing
 */

type MessageHandler = (data: any) => void;
type ConnectionStatus = 'CONNECTING' | 'CONNECTED' | 'DISCONNECTED' | 'RECONNECTING';

interface Subscription {
  channel: string;
  handler: MessageHandler;
}

export class WebSocketManager {
  private ws: WebSocket | null = null;
  private url: string;
  private reconnectAttempts = 0;
  private maxReconnectAttempts = 10;
  private baseDelay = 1000;
  private pingInterval: ReturnType<typeof setInterval> | null = null;
  private status: ConnectionStatus = 'DISCONNECTED';
  private subscriptions: Subscription[] = [];
  private statusCallbacks: Array<(status: ConnectionStatus) => void> = [];

  constructor(url: string) {
    this.url = url;
  }

  connect(): void {
    if (this.ws?.readyState === WebSocket.OPEN) return;

    this.status = 'CONNECTING';
    this.notifyStatus();

    try {
      this.ws = new WebSocket(this.url);

      this.ws.onopen = () => {
        this.status = 'CONNECTED';
        this.reconnectAttempts = 0;
        this.notifyStatus();
        this.startPing();
        this.resubscribe();
      };

      this.ws.onmessage = (event) => {
        try {
          const message = JSON.parse(event.data);
          this.dispatchMessage(message);
        } catch {
          // Ignore parse errors
        }
      };

      this.ws.onclose = (event) => {
        this.status = 'DISCONNECTED';
        this.stopPing();
        this.notifyStatus();

        if (!event.wasClean && this.reconnectAttempts < this.maxReconnectAttempts) {
          this.scheduleReconnect();
        }
      };

      this.ws.onerror = () => {
        // onclose will be called after onerror
      };
    } catch (err) {
      this.scheduleReconnect();
    }
  }

  disconnect(): void {
    this.maxReconnectAttempts = 0; // Prevent reconnect
    this.stopPing();
    if (this.ws) {
      this.ws.close(1000, 'Client disconnect');
      this.ws = null;
    }
    this.status = 'DISCONNECTED';
    this.notifyStatus();
  }

  subscribe(channel: string, handler: MessageHandler): void {
    this.subscriptions.push({ channel, handler });

    if (this.ws?.readyState === WebSocket.OPEN) {
      this.sendSubscription('SUBSCRIBE', [channel]);
    }
  }

  unsubscribe(channel: string): void {
    this.subscriptions = this.subscriptions.filter((s) => s.channel !== channel);

    if (this.ws?.readyState === WebSocket.OPEN) {
      this.sendSubscription('UNSUBSCRIBE', [channel]);
    }
  }

  onStatus(callback: (status: ConnectionStatus) => void): void {
    this.statusCallbacks.push(callback);
  }

  getStatus(): ConnectionStatus {
    return this.status;
  }

  private sendSubscription(method: string, params: string[]): void {
    if (this.ws?.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify({
        method,
        params,
        id: Date.now(),
      }));
    }
  }

  private dispatchMessage(message: any): void {
    const stream = message.stream;
    if (!stream) return;

    for (const sub of this.subscriptions) {
      // Match channel (e.g., "btcusdt@depth20" matches "btcusdt@depth20@100ms")
      if (stream.startsWith(sub.channel) || stream === sub.channel) {
        try {
          sub.handler(message.data);
        } catch (err) {
          console.error(`Error handling message for ${sub.channel}:`, err);
        }
      }
    }
  }

  private resubscribe(): void {
    const channels = this.subscriptions.map((s) => s.channel);
    if (channels.length > 0) {
      this.sendSubscription('SUBSCRIBE', channels);
    }
  }

  private scheduleReconnect(): void {
    this.status = 'RECONNECTING';
    this.notifyStatus();

    const delay = Math.min(
      this.baseDelay * Math.pow(2, this.reconnectAttempts),
      30000
    );

    this.reconnectAttempts++;

    setTimeout(() => {
      console.log(`WebSocket reconnecting... attempt ${this.reconnectAttempts}`);
      this.connect();
    }, delay);
  }

  private startPing(): void {
    this.pingInterval = setInterval(() => {
      if (this.ws?.readyState === WebSocket.OPEN) {
        this.ws.send(JSON.stringify({ method: 'PING' }));
      }
    }, 30000);
  }

  private stopPing(): void {
    if (this.pingInterval) {
      clearInterval(this.pingInterval);
      this.pingInterval = null;
    }
  }

  private notifyStatus(): void {
    for (const cb of this.statusCallbacks) {
      cb(this.status);
    }
  }
}

// Singleton instances
let publicWs: WebSocketManager | null = null;
let privateWs: WebSocketManager | null = null;

export function getPublicWs(): WebSocketManager {
  if (!publicWs) {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const host = window.location.host;
    publicWs = new WebSocketManager(`${protocol}//${host}/ws/public`);
    publicWs.connect();
  }
  return publicWs;
}

export function getPrivateWs(): WebSocketManager {
  if (!privateWs) {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const host = window.location.host;
    privateWs = new WebSocketManager(`${protocol}//${host}/ws/private`);
  }
  return privateWs;
}

export function connectPrivateWs(token: string): WebSocketManager {
  const ws = getPrivateWs();
  // Add auth token as query param
  ws.connect();
  return ws;
}

export function disconnectAll(): void {
  publicWs?.disconnect();
  privateWs?.disconnect();
  publicWs = null;
  privateWs = null;
}
