export interface Upstream {
  id: string; name: string; baseUrl: string; timeoutMs: number; enabled: boolean;
  description: string; toolCount: number; breaker: "CLOSED" | "OPEN" | "HALF_OPEN";
  consecutiveFailures: number;
}

export interface Tool {
  qualified: string; upstream: string; name: string; description: string;
  destructive: boolean; readOnly: boolean; inputSchema: any;
}

export interface ApiKey {
  id: string; secret: string; label: string; scopes: string[];
  capacity: number; refillPerSec: number; revoked: boolean; tokensNow: number;
}

export interface AuditEvent {
  seq: number; ts: number; keyId: string; keyLabel: string; upstream: string;
  tool: string; argsDigest: string; outcome: string; latencyMs: number; note: string | null;
}

export interface InvokeResult {
  status: number; outcome: string; latencyMs: number; retryAfterMs: number;
  error: string | null; body: any;
}
