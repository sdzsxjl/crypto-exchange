import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { marketApi } from '../services/api';
import type { TradingPair, Ticker } from '../types/api';
import { TrendingUp, TrendingDown, Search } from 'lucide-react';

export default function MarketPage() {
  const [pairs, setPairs] = useState<TradingPair[]>([]);
  const [tickers, setTickers] = useState<Record<string, Ticker>>({});
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const fetchData = async () => {
      try {
        const pairsRes = await marketApi.getPairs();
        setPairs(pairsRes.data.data || []);
      } catch (err) {
        // Demo fallback data
        setPairs([
          { id: 1, symbol: 'BTCUSDT', baseCurrency: 'BTC', quoteCurrency: 'USDT', pricePrecision: 2, qtyPrecision: 5, minOrderQty: '0.00001', minOrderNotional: '10', makerFeeRate: '0.001', takerFeeRate: '0.001', status: 'ACTIVE' },
          { id: 2, symbol: 'ETHUSDT', baseCurrency: 'ETH', quoteCurrency: 'USDT', pricePrecision: 2, qtyPrecision: 4, minOrderQty: '0.0001', minOrderNotional: '10', makerFeeRate: '0.001', takerFeeRate: '0.001', status: 'ACTIVE' },
          { id: 3, symbol: 'BNBUSDT', baseCurrency: 'BNB', quoteCurrency: 'USDT', pricePrecision: 2, qtyPrecision: 3, minOrderQty: '0.001', minOrderNotional: '10', makerFeeRate: '0.001', takerFeeRate: '0.001', status: 'ACTIVE' },
          { id: 4, symbol: 'SOLUSDT', baseCurrency: 'SOL', quoteCurrency: 'USDT', pricePrecision: 2, qtyPrecision: 2, minOrderQty: '0.01', minOrderNotional: '10', makerFeeRate: '0.001', takerFeeRate: '0.001', status: 'ACTIVE' },
          { id: 5, symbol: 'XRPUSDT', baseCurrency: 'XRP', quoteCurrency: 'USDT', pricePrecision: 4, qtyPrecision: 1, minOrderQty: '0.1', minOrderNotional: '10', makerFeeRate: '0.001', takerFeeRate: '0.001', status: 'ACTIVE' },
        ]);

        // Mock tickers
        const mockTickers: Record<string, Ticker> = {};
        const mockPrices: Record<string, number> = {
          BTCUSDT: 43000, ETHUSDT: 2300, BNBUSDT: 310, SOLUSDT: 105, XRPUSDT: 0.62,
        };
        for (const pair of pairs) {
          const price = mockPrices[pair.symbol] || 100;
          const change = (Math.random() - 0.5) * 5;
          mockTickers[pair.symbol] = {
            symbol: pair.symbol,
            lastPrice: price.toFixed(pair.pricePrecision),
            priceChange: (price * change / 100).toFixed(pair.pricePrecision),
            priceChangePercent: change.toFixed(2),
            high24h: (price * 1.03).toFixed(pair.pricePrecision),
            low24h: (price * 0.97).toFixed(pair.pricePrecision),
            volume24h: (Math.random() * 10000).toFixed(2),
            quoteVolume24h: (Math.random() * 500000000).toFixed(2),
          };
        }
        setTickers(mockTickers);
      } finally {
        setLoading(false);
      }
    };
    fetchData();
  }, []);

  const filteredPairs = pairs.filter(
    (p) => p.symbol.toLowerCase().includes(search.toLowerCase()) && p.status === 'ACTIVE'
  );

  return (
    <div className="max-w-6xl mx-auto px-4 py-8">
      <div className="mb-6">
        <h1 className="text-2xl font-bold mb-2">Market</h1>
        <div className="relative max-w-sm">
          <Search size={16} className="absolute left-3 top-1/2 -translate-y-1/2 text-gray-500" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="input-field w-full pl-9"
            placeholder="Search symbol..."
          />
        </div>
      </div>

      <div className="card overflow-hidden">
        <div className="grid grid-cols-5 gap-4 px-4 py-3 text-xs text-gray-500 border-b border-gray-800">
          <span>Pair</span>
          <span className="text-right">Last Price</span>
          <span className="text-right">24h Change</span>
          <span className="text-right">24h High</span>
          <span className="text-right">24h Volume</span>
        </div>

        {loading ? (
          <div className="p-8 text-center text-gray-500">Loading...</div>
        ) : (
          filteredPairs.map((pair) => {
            const ticker = tickers[pair.symbol];
            const change = ticker ? parseFloat(ticker.priceChangePercent) : 0;
            return (
              <Link
                key={pair.id}
                to={`/market/${pair.symbol}`}
                className="grid grid-cols-5 gap-4 px-4 py-3 text-sm hover:bg-gray-800/50 transition-colors border-b border-gray-800/50"
              >
                <div>
                  <span className="font-medium">{pair.baseCurrency}</span>
                  <span className="text-gray-500 ml-1">/{pair.quoteCurrency}</span>
                </div>
                <span className="text-right font-mono">
                  {ticker ? ticker.lastPrice : '--'}
                </span>
                <span
                  className={`text-right font-mono flex items-center justify-end gap-1 ${
                    change >= 0 ? 'text-green-market' : 'text-red-market'
                  }`}
                >
                  {change >= 0 ? <TrendingUp size={14} /> : <TrendingDown size={14} />}
                  {ticker ? `${ticker.priceChangePercent}%` : '--'}
                </span>
                <span className="text-right font-mono text-gray-400">
                  {ticker ? ticker.high24h : '--'}
                </span>
                <span className="text-right font-mono text-gray-400">
                  {ticker ? parseFloat(ticker.volume24h).toFixed(2) : '--'}
                </span>
              </Link>
            );
          })
        )}
      </div>
    </div>
  );
}
