import axios, { AxiosError, InternalAxiosRequestConfig } from 'axios';
import type { ApiResponse } from '../types/api';

const apiClient = axios.create({
  baseURL: '/api/v1',
  timeout: 15000,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Request interceptor: attach access token
apiClient.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = localStorage.getItem('accessToken');
  if (token && config.headers) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// Response interceptor: handle token refresh
let isRefreshing = false;
let failedQueue: Array<{
  resolve: (value: unknown) => void;
  reject: (reason: unknown) => void;
}> = [];

const processQueue = (error: unknown, token: string | null) => {
  failedQueue.forEach((prom) => {
    if (error) {
      prom.reject(error);
    } else {
      prom.resolve(token);
    }
  });
  failedQueue = [];
};

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as InternalAxiosRequestConfig & { _retry?: boolean };

    if (error.response?.status === 401 && !originalRequest._retry) {
      if (isRefreshing) {
        return new Promise((resolve, reject) => {
          failedQueue.push({ resolve, reject });
        }).then((token) => {
          if (originalRequest.headers) {
            originalRequest.headers.Authorization = `Bearer ${token}`;
          }
          return apiClient(originalRequest);
        });
      }

      originalRequest._retry = true;
      isRefreshing = true;

      const refreshToken = localStorage.getItem('refreshToken');
      if (!refreshToken) {
        localStorage.clear();
        window.location.href = '/login';
        return Promise.reject(error);
      }

      try {
        const { data } = await axios.post('/api/v1/account/refresh', { refreshToken });
        const newAccessToken = (data as ApiResponse<{ accessToken: string; refreshToken: string }>).data.accessToken;
        const newRefreshToken = (data as ApiResponse<{ accessToken: string; refreshToken: string }>).data.refreshToken;

        localStorage.setItem('accessToken', newAccessToken);
        localStorage.setItem('refreshToken', newRefreshToken);

        processQueue(null, newAccessToken);

        if (originalRequest.headers) {
          originalRequest.headers.Authorization = `Bearer ${newAccessToken}`;
        }
        return apiClient(originalRequest);
      } catch (refreshError) {
        processQueue(refreshError, null);
        localStorage.clear();
        window.location.href = '/login';
        return Promise.reject(refreshError);
      } finally {
        isRefreshing = false;
      }
    }

    return Promise.reject(error);
  }
);

// Auth API
export const authApi = {
  register: (data: { email: string; password: string; phone?: string; refCode?: string }) =>
    apiClient.post<ApiResponse<{ accessToken: string; refreshToken: string; expiresIn: number; user: any }>>('/account/register', data),

  login: (data: { email: string; password: string; twoFactorCode?: string }) =>
    apiClient.post<ApiResponse<{ accessToken: string; refreshToken: string; expiresIn: number; user: any }>>('/account/login', data),

  getMe: () =>
    apiClient.get<ApiResponse<any>>('/account/me'),

  logout: () =>
    apiClient.post('/account/logout'),

  generate2FA: () =>
    apiClient.post<ApiResponse<{ secret: string; qrCodeUri: string }>>('/account/2fa/generate'),

  enable2FA: (code: string) =>
    apiClient.post('/account/2fa/enable', { code }),
};

// Market API
export const marketApi = {
  getPairs: () =>
    apiClient.get('/market/pairs'),

  getTicker: (symbol: string) =>
    apiClient.get(`/market/ticker/${symbol}`),

  getKlines: (symbol: string, interval: string, limit: number = 500) =>
    apiClient.get(`/market/klines`, { params: { symbol, interval, limit } }),

  getDepth: (symbol: string, limit: number = 100) =>
    apiClient.get(`/market/depth/${symbol}`, { params: { limit } }),
};

// Spot Trading API
export const spotApi = {
  placeOrder: (data: {
    symbol: string;
    side: 'BUY' | 'SELL';
    type: 'LIMIT' | 'MARKET';
    price?: string;
    quantity: string;
    timeInForce?: 'GTC' | 'IOC' | 'FOK';
  }) => apiClient.post('/spot/order', data),

  cancelOrder: (orderId: string) =>
    apiClient.delete(`/spot/order/${orderId}`),

  getOrders: (symbol: string, status?: string) =>
    apiClient.get('/spot/orders', { params: { symbol, status } }),

  getTrades: (symbol: string, limit: number = 100) =>
    apiClient.get('/spot/trades', { params: { symbol, limit } }),
};

// Wallet API
export const walletApi = {
  getBalances: () =>
    apiClient.get('/wallet/balances'),

  getDepositAddress: (currency: string) =>
    apiClient.get(`/wallet/deposit/address/${currency}`),

  withdraw: (data: {
    currency: string;
    address: string;
    amount: string;
    network?: string;
  }) => apiClient.post('/wallet/withdraw', data),

  getTransactions: (params: { currency?: string; type?: string; page?: number; size?: number }) =>
    apiClient.get('/wallet/transactions', { params }),
};

export default apiClient;
