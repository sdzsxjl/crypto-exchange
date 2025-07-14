import { create } from 'zustand';
import type { Ticker, TradingPair, OrderBook } from '../types/api';

interface MarketState {
  pairs: TradingPair[];
  tickers: Record<string, Ticker>;
  orderBook: Record<string, OrderBook>;
  selectedPair: string | null;

  setPairs: (pairs: TradingPair[]) => void;
  updateTicker: (symbol: string, ticker: Ticker) => void;
  updateOrderBook: (symbol: string, book: OrderBook) => void;
  setSelectedPair: (symbol: string) => void;
}

export const useMarketStore = create<MarketState>((set) => ({
  pairs: [],
  tickers: {},
  orderBook: {},
  selectedPair: null,

  setPairs: (pairs) => set({ pairs }),

  updateTicker: (symbol, ticker) =>
    set((state) => ({
      tickers: { ...state.tickers, [symbol]: ticker },
    })),

  updateOrderBook: (symbol, book) =>
    set((state) => ({
      orderBook: { ...state.orderBook, [symbol]: book },
    })),

  setSelectedPair: (symbol) => set({ selectedPair: symbol }),
}));
