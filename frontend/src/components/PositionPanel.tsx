import { useState } from 'react';

interface Position {
  id: number;
  symbol: string;
  side: 'LONG' | 'SHORT';
  leverage: number;
  entryPrice: string;
  markPrice: string;
  qty: string;
  margin: string;
  unrealizedPnl: string;
  pnlPercent: string;
  liquidationPrice: string;
}

const MOCK_POSITIONS: Position[] = [
  {
    id: 1, symbol: 'BTCUSDT_PERP', side: 'LONG', leverage: 10,
    entryPrice: '42800.00', markPrice: '43250.00', qty: '0.500',
    margin: '2140.00', unrealizedPnl: '+225.00', pnlPercent: '+10.51%',
    liquidationPrice: '38520.00',
  },
  {
    id: 2, symbol: 'ETHUSDT_PERP', side: 'SHORT', leverage: 5,
    entryPrice: '2350.00', markPrice: '2300.00', qty: '2.000',
    margin: '940.00', unrealizedPnl: '+100.00', pnlPercent: '+10.64%',
    liquidationPrice: '2820.00',
  },
];

export default function PositionPanel() {
  const [positions] = useState<Position[]>(MOCK_POSITIONS);

  return (
    <div className="flex-1">
      <div className="px-3 py-2 border-b border-gray-800 flex justify-between items-center">
        <h3 className="text-xs font-medium text-gray-400">
          持仓 ({positions.length})
        </h3>
        <span className="text-[10px] text-gray-600">全部平仓</span>
      </div>

      {positions.length === 0 ? (
        <div className="p-4 text-center text-xs text-gray-600">暂无持仓</div>
      ) : (
        positions.map((pos) => {
          const isProfit = pos.unrealizedPnl.startsWith('+');
          return (
            <div key={pos.id} className="p-3 border-b border-gray-800/50 hover:bg-gray-800/30">
              {/* Header row */}
              <div className="flex justify-between items-center mb-2">
                <div className="flex items-center gap-2">
                  <span className={`px-1.5 py-0.5 rounded text-[11px] font-medium ${
                    pos.side === 'LONG' ? 'bg-green-market/20 text-green-market' : 'bg-red-market/20 text-red-market'
                  }`}>
                    {pos.side === 'LONG' ? '多' : '空'}
                  </span>
                  <span className="text-xs font-medium">{pos.symbol.replace('_PERP', '')}</span>
                  <span className="text-[10px] text-gray-500">{pos.leverage}x</span>
                </div>
                <span className={`text-xs font-mono font-medium ${isProfit ? 'text-green-market' : 'text-red-market'}`}>
                  {pos.unrealizedPnl}
                </span>
              </div>

              {/* Detail grid */}
              <div className="grid grid-cols-3 gap-x-2 gap-y-1 text-[11px]">
                <div>
                  <span className="text-gray-600">数量</span>
                  <span className="font-mono ml-1">{pos.qty}</span>
                </div>
                <div>
                  <span className="text-gray-600">开仓价</span>
                  <span className="font-mono ml-1">{pos.entryPrice}</span>
                </div>
                <div>
                  <span className="text-gray-600">标记价</span>
                  <span className="font-mono ml-1">{pos.markPrice}</span>
                </div>
                <div>
                  <span className="text-gray-600">保证金</span>
                  <span className="font-mono ml-1">{pos.margin}</span>
                </div>
                <div>
                  <span className="text-gray-600">收益率</span>
                  <span className={`font-mono ml-1 ${isProfit ? 'text-green-market' : 'text-red-market'}`}>
                    {pos.pnlPercent}
                  </span>
                </div>
                <div>
                  <span className="text-gray-600">强平</span>
                  <span className="font-mono ml-1 text-yellow-400">{pos.liquidationPrice}</span>
                </div>
              </div>

              {/* Action buttons */}
              <div className="flex gap-2 mt-2">
                <button className="flex-1 py-1 text-[11px] rounded bg-green-market/20 text-green-market hover:bg-green-market/30">
                  平仓
                </button>
                <button className="flex-1 py-1 text-[11px] rounded bg-gray-700/50 text-gray-400 hover:bg-gray-700">
                  止盈止损
                </button>
              </div>
            </div>
          );
        })
      )}
    </div>
  );
}
