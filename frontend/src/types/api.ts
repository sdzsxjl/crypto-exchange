// API response types
export interface ApiResponse<T> {
  code: number;
  msg: string;
  timestamp: number;
  data: T;
}

// Auth
export interface LoginRequest {
  email: string;
  password: string;
  twoFactorCode?: string;
}

export interface RegisterRequest {
  email: string;
  password: string;
  phone?: string;
  refCode?: string;
}

export interface LoginResponse {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
  user: UserInfo;
}

export interface UserInfo {
  id: number;
  uid: string;
  email: string;
  phone: string;
  kycLevel: 'NONE' | 'BASIC' | 'ADVANCED';
  googleAuthEnabled: boolean;
  refCode: string;
}

// Trading
export interface TradingPair {
  id: number;
  symbol: string;
  baseCurrency: string;
  quoteCurrency: string;
  pricePrecision: number;
  qtyPrecision: number;
  minOrderQty: string;
  minOrderNotional: string;
  makerFeeRate: string;
  takerFeeRate: string;
  status: 'ACTIVE' | 'PAUSED' | 'DELISTED';
}

export interface Ticker {
  symbol: string;
  lastPrice: string;
  priceChange: string;
  priceChangePercent: string;
  high24h: string;
  low24h: string;
  volume24h: string;
  quoteVolume24h: string;
}

export interface OrderBookLevel {
  price: string;
  amount: string;
  total: string;
}

export interface OrderBook {
  symbol: string;
  lastUpdateId: number;
  bids: OrderBookLevel[];
  asks: OrderBookLevel[];
}

// Wallet
export interface WalletBalance {
  currency: string;
  currencyId: number;
  walletType: 'SPOT' | 'MARGIN' | 'CONTRACT' | 'EARN';
  balance: string;
  frozenBalance: string;
  availableBalance: string;
}

export interface DepositAddress {
  currency: string;
  address: string;
  chain: string;
}

export interface Transaction {
  id: number;
  currency: string;
  type: 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER';
  amount: string;
  fee: string;
  status: string;
  txHash: string;
  createdAt: string;
}
