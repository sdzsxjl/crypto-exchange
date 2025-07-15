import { useState, useEffect, useCallback } from 'react';
import { useParams } from 'react-router-dom';
import { useAuthStore } from '../stores/authStore';
import OrderBook from '../components/OrderBook';
import OrderForm from '../components/OrderForm';
import KlineChart from '../components/KlineChart';
import { TrendingUp, TrendingDown } from 'lucide-react';

// Mock data for demo
const MOCK_TICKER = {
  symbol: 'BTCUSDT',
  lastPrice: '43250.00',
  priceChange: '+320.50',
  priceChangePercent: '+0.75',
  high24h: '43600.00',
  low24h: '42800.00',
  volume24h: '15234.56',
};

export default function TradingPage() {
  const { symbol } = useParams<{ symbol: string }>();
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
  const [ticker, setTicker] = useState(MOCK_TICKER);
  const [selectedInterval, setSelectedInterval] = useState('1h');

  // Update mock ticker on interval
  useEffect(() => {
    const interval = setInterval(() => {
      const change = (Math.random() - 0.5) * 20;
      const lastPrice = (43250 + change).toFixed(2);
      setTicker((prev) => ({
        ...prev,
        lastPrice,
        priceChange: change >= 0 ? `+${change.toFixed(2)}` : change.toFixed(2),
        priceChangePercent: change >= 0 ? `+${(change / 43250 * 100).toFixed(2)}` : `${(change / 43250 * 100).toFixed(2)}`,
      }));
    }, 2000);
    return () => clearInterval(interval);
  }, []);

  const change = parseFloat(ticker.priceChangePercent);

  return (
    <div className="h-[calc(100vh-120px)] flex flex-col">
      {/* Ticker bar */}
      <div className="bg-gray-900 border-b border-gray-800 px-4 py-2 flex items-center gap-6 text-sm">
        <h1 className="text-lg font-bold">{symbol || 'BTCUSDT'}</h1>
        <span className="text-xl font-mono font-bold">{ticker.lastPrice}</span>
        <span
          className={`font-mono flex items-center gap-1 ${
            change >= 0 ? 'text-green-market' : 'text-red-market'
          }`}
        >
          {change >= 0 ? <TrendingUp size={16} /> : <TrendingDown size={16} />}
          {ticker.priceChangePercent}%
        </span>
        <span className="text-gray-500">
          24h H: <span className="text-white">{ticker.high24h}</span>
        </span>
        <span className="text-gray-500">
          24h L: <span className="text-white">{ticker.low24h}</span>
        </span>
        <span className="text-gray-500">
          24h Vol: <span className="text-white">{ticker.volume24h} BTC</span>
        </span>

        {/* Interval selector */}
        <div className="ml-auto flex gap-1">
          {['1m', '5m', '15m', '1h', '4h', '1d'].map((tf) => (
            <button
              key={tf}
              onClick={() => setSelectedInterval(tf)}
              className={`px-2 py-0.5 text-xs rounded ${
                selectedInterval === tf
                  ? 'bg-primary-600 text-white'
                  : 'text-gray-400 hover:text-white'
              }`}
            >
              {tf}
            </button>
          ))}
        </div>
      </div>

      {/* Main trading grid */}
      <div className="flex-1 grid grid-cols-[1fr_300px_300px] gap-0">
        {/* Chart area */}
        <div className="flex flex-col border-r border-gray-800">
          <KlineChart symbol={symbol || 'BTCUSDT'} interval={selectedInterval} />
        </div>

        {/* Order book */}
        <div className="border-r border-gray-800">
          <OrderBook symbol={symbol || 'BTCUSDT'} />
        </div>

        {/* Order form + open orders */}
        <div className="flex flex-col overflow-y-auto">
          {isAuthenticated ? (
            <>
              <OrderForm symbol={symbol || 'BTCUSDT'} />
              {/* Open orders stub */}
              <div className="p-3">
                <h3 className="text-sm font-medium text-gray-400 mb-2">Open Orders</h3>
                <div className="text-xs text-gray-600 text-center py-4">No open orders</div>
              </div>
            </>
          ) : (
            <div className="p-6 text-center text-gray-500 text-sm">
              Please login to trade
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
