/**
 * App-facing API v1 契约（Android 客户端与 Admin Web 共用，浏览器安全：只含类型/常量）。
 * 规则来自 Sondy Foundation Kit 3.0（01_PRODUCT.md / 02_CLOUD.md）。
 * 时间：ISO 8601 UTC 字符串；金额：人民币分整数；额度：非负整数内部单位。
 */

export const API_VERSION = 'v1';

export type IsoDateTime = string;
export type PlanId = 'free' | 'go' | 'plus' | 'pro';

export interface SuccessEnvelope<T> {
  data: T;
  requestId: string;
  serverTime: IsoDateTime;
}

export interface ErrorEnvelope {
  error: { code: ErrorCode; message: string; details: Record<string, unknown> };
  requestId: string;
  serverTime: IsoDateTime;
}

export interface ListData<T> {
  items: T[];
  nextCursor: string | null;
}

export type ErrorCode =
  | 'VALIDATION_ERROR'
  | 'AUTH_REQUIRED'
  | 'SESSION_EXPIRED'
  | 'FORBIDDEN'
  | 'OWNER_REQUIRED'
  | 'ACCOUNT_BANNED'
  | 'ENTITLEMENT_REQUIRED'
  | 'NOT_FOUND'
  | 'REVISION_CONFLICT'
  | 'IDEMPOTENCY_CONFLICT'
  | 'INVALID_ORDER_STATE'
  | 'QUOTE_EXPIRED'
  | 'QUOTE_STALE'
  | 'PLAN_NOT_AVAILABLE'
  | 'REDEMPTION_INVALID'
  | 'FULFILLMENT_PENDING'
  | 'QUOTA_EXHAUSTED'
  | 'PROVIDER_RATE_LIMITED'
  | 'RATE_LIMITED'
  | 'FEATURE_DISABLED'
  | 'MAINTENANCE'
  | 'PROVIDER_ERROR'
  | 'SERVICE_UNAVAILABLE'
  | 'INTERNAL_ERROR';

export const ERROR_HTTP_STATUS: Record<ErrorCode, number> = {
  VALIDATION_ERROR: 400,
  AUTH_REQUIRED: 401,
  SESSION_EXPIRED: 401,
  FORBIDDEN: 403,
  OWNER_REQUIRED: 403,
  ACCOUNT_BANNED: 403,
  ENTITLEMENT_REQUIRED: 403,
  NOT_FOUND: 404,
  REVISION_CONFLICT: 409,
  IDEMPOTENCY_CONFLICT: 409,
  INVALID_ORDER_STATE: 409,
  QUOTE_EXPIRED: 409,
  QUOTE_STALE: 409,
  PLAN_NOT_AVAILABLE: 409,
  REDEMPTION_INVALID: 409,
  FULFILLMENT_PENDING: 409,
  QUOTA_EXHAUSTED: 429,
  PROVIDER_RATE_LIMITED: 429,
  RATE_LIMITED: 429,
  FEATURE_DISABLED: 503,
  MAINTENANCE: 503,
  PROVIDER_ERROR: 502,
  SERVICE_UNAVAILABLE: 503,
  INTERNAL_ERROR: 500,
};

export interface MetaView {
  apiVersion: string;
  serviceVersion: string;
  environment: string;
  serverTime: IsoDateTime;
  features: {
    commerceEnabled: boolean;
    builtinGenerationEnabled: boolean;
    customLlmEnabled: boolean;
    customTtsEnabled: boolean;
    ownerAuthConfigured: boolean;
  };
}

export interface UserView {
  userId: string;
  githubId: string;
  githubLogin: string;
  avatarUrl: string | null;
  status: 'ACTIVE' | 'BANNED';
  createdAt: IsoDateTime;
}

export interface Entitlements {
  builtinLlm: boolean;
  builtinTts: boolean;
  customLlm: boolean;
  customTts: boolean;
}

export type SubscriptionActionType = 'purchase' | 'renew' | 'upgrade';

export interface AvailableAction {
  action: SubscriptionActionType;
  targetPlan: PlanId;
}

export interface SubscriptionView {
  plan: PlanId;
  status: 'FREE' | 'ACTIVE' | 'REVOKED';
  periodStart: IsoDateTime | null;
  periodEnd: IsoDateTime | null;
  validUntil: IsoDateTime | null;
  revision: number;
  entitlements: Entitlements;
  availableActions: AvailableAction[];
}

export interface PlanOffer {
  plan: PlanId;
  action: SubscriptionActionType;
  monthlyPriceMinor: number;
  currency: 'CNY';
  entitlementSummary: Entitlements;
  planVersion: string;
}

export interface QuoteView {
  quoteId: string;
  action: SubscriptionActionType;
  targetPlan: PlanId;
  fromPlan: PlanId;
  amountMinor: number;
  currency: 'CNY';
  planVersion: string;
  subscriptionRevision: number;
  periodStart: IsoDateTime;
  periodEnd: IsoDateTime;
  expiresAt: IsoDateTime;
}

export type AppOrderStatus =
  | 'PENDING_PAYMENT'
  | 'PAYMENT_VERIFYING'
  | 'PAID_PENDING_FULFILLMENT'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'FULFILLMENT_ERROR';

export interface OrderView {
  orderId: string;
  action: SubscriptionActionType;
  targetPlan: PlanId;
  amountMinor: number;
  currency: 'CNY';
  status: AppOrderStatus;
  createdAt: IsoDateTime;
  expiresAt: IsoDateTime;
  paidAt: IsoDateTime | null;
  completedAt: IsoDateTime | null;
  quoteSnapshot: Record<string, unknown>;
  subscriptionRevision: number;
  paymentMethod: 'redemption_code';
  fulfillmentErrorCode: string | null;
}

export type QuotaWindowKind = 'rolling_5h' | 'week' | 'month';

export interface QuotaWindow {
  kind: QuotaWindowKind;
  usedPercent: number;
  remainingPercent: number;
  windowStart: IsoDateTime;
  windowEnd: IsoDateTime;
  nextRecoveryAt: IsoDateTime | null;
  eligibleAt: IsoDateTime | null;
  blocked: boolean;
}

export interface QuotaView {
  plan: PlanId;
  policyVersion: string;
  windows: QuotaWindow[];
}

export interface VoiceView {
  voiceId: string;
  name: string;
  provider: string;
  providerVoiceId: string;
  locale: string;
  tags: string[];
  previewUrl: string | null;
  narratorEligible: boolean;
  autoMatchEligible: boolean;
  sortOrder: number;
  enabled: boolean;
}

export interface ReleaseView {
  versionName: string;
  versionCode: number;
  minSupportedVersionCode: number;
  downloadUrl: string;
  releaseNotes: string[];
  publishedAt: IsoDateTime;
}

export interface AnnouncementView {
  id: string;
  title: string;
  body: string;
  startAt: IsoDateTime;
  endAt: IsoDateTime;
  targetPlans: PlanId[] | 'all';
}

export interface AppConfigView {
  configVersion: number;
  features: Record<string, boolean | number>;
  maintenance: { global: boolean; llm: boolean; tts: boolean; purchase: boolean; note: string };
  defaultModels: { llm: string; tts: string };
  defaultVoicePolicy: string;
  maintenanceNotice: string;
}

export interface AuthTokenView {
  accessToken: string;
  refreshToken: string;
  accessExpiresAt: IsoDateTime;
  refreshExpiresAt: IsoDateTime;
  user: UserView;
}

export interface MobileLoginStartView {
  loginId: string;
  authorizationUrl: string;
  expiresAt: IsoDateTime;
}

export interface GenerationDisabledView {
  code: 'FEATURE_DISABLED';
  message: string;
  available: false;
}
