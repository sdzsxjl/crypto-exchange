import { useState, useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { useAuthStore } from '../stores/authStore';
import KlineChart from '../components/KlineChart';
import OrderBook from '../components/OrderBook';
import PositionPanel from '../components/PositionPanel';
import { TrendingUp, TrendingDown } from 'lucide-react';

const MOCK_CONTRACT = {
  symbol: 'BTCUSDT_PERP',
  markPrice: '43250.00',
  indexPrice: '43248.50',
  fundingRate: '+0.0100%',
  nextFunding: '6h 32m',
  openInterest: '12,345.67 BTC',
  maxLeverage: '125x',
};

export default function ContractTradingPage() {
  const { symbol } = useParams<{ symbol: string }>();
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
  const [leverage, setLeverage] = useState(10);
  const [side, setSide] = useState<'BUY' | 'SELL'>('BUY');
  const [orderType, setOrderType] = useState<'LIMIT' | 'MARKET'>('LIMIT');
  const [price, setPrice] = useState('');
  const [qty, setQty] = useState('');
  const [orderError, setOrderError] = useState('');
  const [tpPrice, setTpPrice] = useState('');
  const [slPrice, setSlPrice] = useState('');

  const handleSubmitOrder = () => {
    setOrderError('');
    if (!qty) { setOrderError('请输入数量'); return; }
    if (orderType === 'LIMIT' && !price) { setOrderError('请输入价格'); return; }
    // Mock order placement
    console.log(`Contract order: ${side} ${qty} BTC @ ${orderType === 'LIMIT' ? price : 'market'} ${leverage}x`);
  };

  // Est. margin = qty * price / leverage
  const estMargin = qty && price
    ? (parseFloat(qty) * parseFloat(price) / leverage).toFixed(2)
    : '--';

  return (
    <div className="h-[calc(100vh-120px)] flex flex-col">
      {/* Contract info bar */}
      <div className="bg-gray-900 border-b border-gray-800 px-4 py-2 flex items-center gap-4 text-xs">
        <h1 className="text-base font-bold">{symbol || 'BTCUSDT_PERP'}</h1>
        <span className="text-red-market font-mono">永续</span>
        <div className="flex gap-4 ml-4">
          <div><span className="text-gray-500">标记价</span> <span className="font-mono ml-1">{MOCK_CONTRACT.markPrice}</span></div>
          <div><span className="text-gray-500">指数价</span> <span className="font-mono ml-1">{MOCK_CONTRACT.indexPrice}</span></div>
          <div><span className="text-gray-500">资金费率</span> <span className="text-green-market font-mono ml-1">{MOCK_CONTRACT.fundingRate}</span></div>
          <div><span className="text-gray-500">下次结算</span> <span className="ml-1">{MOCK_CONTRACT.nextFunding}</span></div>
        </div>
        <div className="ml-auto text-gray-500">
          24h成交量 <span className="text-white ml-1">{MOCK_CONTRACT.openInterest}</span>
        </div>
      </div>

      {/* Main grid: chart | orderbook | positions+form */}
      <div className="flex-1 grid grid-cols-[1fr_280px_320px] gap-0">
        {/* Chart */}
        <div className="flex flex-col border-r border-gray-800">
          <KlineChart symbol={(symbol || 'BTCUSDT')} interval="15m" />
        </div>

        {/* Order book */}
        <div className="border-r border-gray-800">
          <OrderBook symbol={(symbol || 'BTCUSDT')} />
        </div>

        {/* Right panel: order form + positions */}
        <div className="flex flex-col overflow-y-auto">
          {isAuthenticated ? (
            <>
              {/* Leverage + order form */}
              <div className="p-3 border-b border-gray-800">
                {/* Side toggle */}
                <div className="flex mb-3">
                  <button
                    onClick={() => setSide('BUY')}
                    className={`flex-1 py-1.5 text-sm font-medium rounded-l-lg ${
                      side === 'BUY' ? 'bg-green-market text-white' : 'bg-gray-800 text-gray-400'}`}>
                    开多
                  </button>
                  <button
                    onClick={() => setSide('SELL')}
                    className={`flex-1 py-1.5 text-sm font-medium rounded-r-lg ${
                      side === 'SELL' ? 'bg-red-market text-white' : 'bg-gray-800 text-gray-400'}`}>
                    开空
                  </button>
                </div>

                {/* Leverage slider */}
                <div className="mb-3">
                  <div className="flex justify-between text-xs mb-1">
                    <span className="text-gray-500">杠杆</span>
                    <span className="font-mono font-bold">{leverage}x</span>
                  </div>
                  <input
                    type="range" min="1" max="125" value={leverage}
                    onChange={(e) => setLeverage(parseInt(e.target.value))}
                    className="w-full h-1.5 bg-gray-700 rounded-lg appearance-none cursor-pointer
                      accent-primary-500"
                  />
                  <div className="flex justify-between text-[10px] text-gray-600 mt-0.5">
                    {[1, 10, 25, 50, 75, 100, 125].map((l) => (
                      <button key={l} onClick={() => setLeverage(l)}
                        className={`px-1 rounded ${leverage === l ? 'text-primary-400' : ''}`}>
                        {l}x
                      </button>
                    ))}
                  </div>
                </div>

                {/* Order type */}
                <div className="flex gap-1 mb-2">
                  {['LIMIT', 'MARKET'].map((t) => (
                    <button key={t} onClick={() => setOrderType(t as any)}
                      className={`flex-1 py-1 text-xs rounded ${
                        orderType === t ? 'bg-gray-700 text-white' : 'text-gray-500'}`}>
                      {t === 'LIMIT' ? '限价' : '市价'}
                    </button>
                  ))}
                </div>

                {orderType === 'LIMIT' && (
                  <div className="mb-2">
                    <label className="text-xs text-gray-500 mb-0.5 block">价格 (USDT)</label>
                    <input type="number" value={price} onChange={(e) => setPrice(e.target.value)}
                      className="input-field w-full text-sm" placeholder="0.00" step="0.01" />
                  </div>
                )}

                <div className="mb-2">
                  <label className="text-xs text-gray-500 mb-0.5 block">数量 (BTC)</label>
                  <input type="number" value={qty} onChange={(e) => setQty(e.target.value)}
                    className="input-field w-full text-sm" placeholder="0.000" step="0.001" />
                </div>

                {/* Est. margin */}
                <div className="flex justify-between text-xs mb-2">
                  <span className="text-gray-500">预估保证金</span>
                  <span className="font-mono">{estMargin} USDT</span>
                </div>

                {/* TP/SL */}
                <div className="grid grid-cols-2 gap-2 mb-3">
                  <div>
                    <label className="text-[10px] text-gray-500 block">止盈</label>
                    <input type="number" value={tpPrice}
                      onChange={(e) => setTpPrice(e.target.value)}
                      className="input-field w-full text-xs py-1" placeholder="可选" />
                  </div>
                  <div>
                    <label className="text-[10px] text-gray-500 block">止损</label>
                    <input type="number" value={slPrice}
                      onChange={(e) => setSlPrice(e.target.value)}
                      className="input-field w-full text-xs py-1" placeholder="可选" />
                  </div>
                </div>

                {orderError && (
                  <div className="mb-2 text-xs text-red-400">{orderError}</div>
                )}

                <button
                  onClick={handleSubmitOrder}
                  className={`w-full py-2.5 text-sm font-medium rounded-lg ${
                    side === 'BUY' ? 'bg-green-market hover:bg-green-market/80' : 'bg-red-market hover:bg-red-market/80'
                  } text-white`}>
                  {side === 'BUY' ? '买入/做多' : '卖出/做空'}
                </button>
              </div>

              {/* Open positions */}
              <PositionPanel />
            </>
          ) : (
            <div className="p-6 text-center text-gray-500 text-sm">
              请先登录再进行合约交易
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
