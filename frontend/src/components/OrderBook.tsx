import { useState, useEffect } from 'react';

interface Level {
  price: string;
  amount: string;
  total: string;
}

interface Props {
  symbol: string;
}

function generateMockOrderBook(centerPrice: number): { bids: Level[]; asks: Level[] } {
  const bids: Level[] = [];
  const asks: Level[] = [];
  let bidTotal = 0;
  let askTotal = 0;

  for (let i = 0; i < 20; i++) {
    const bidPrice = (centerPrice - i * 0.5 - Math.random() * 0.5).toFixed(2);
    const askPrice = (centerPrice + (i + 1) * 0.5 + Math.random() * 0.5).toFixed(2);
    const bidAmt = (Math.random() * 3 + 0.1).toFixed(5);
    const askAmt = (Math.random() * 3 + 0.1).toFixed(5);
    bidTotal += parseFloat(bidAmt);
    askTotal += parseFloat(askAmt);

    bids.push({ price: bidPrice, amount: bidAmt, total: bidTotal.toFixed(5) });
    asks.push({ price: askPrice, amount: askAmt, total: askTotal.toFixed(5) });
  }

  return { bids, asks };
}

export default function OrderBook({ symbol }: Props) {
  const [book, setBook] = useState(() => generateMockOrderBook(43250));
  const maxTotal = Math.max(
    parseFloat(book.bids[book.bids.length - 1]?.total || '0'),
    parseFloat(book.asks[book.asks.length - 1]?.total || '0')
  );

  useEffect(() => {
    const interval = setInterval(() => {
      setBook(generateMockOrderBook(43250 + (Math.random() - 0.5) * 20));
    }, 2000);
    return () => clearInterval(interval);
  }, []);

  return (
    <div className="h-full flex flex-col">
      <div className="px-3 py-2 border-b border-gray-800">
        <h3 className="text-xs font-medium text-gray-400">Order Book</h3>
      </div>

      {/* Header */}
      <div className="grid grid-cols-3 gap-2 px-3 py-1.5 text-[10px] text-gray-600">
        <span>Price (USDT)</span>
        <span className="text-right">Amount (BTC)</span>
        <span className="text-right">Total</span>
      </div>

      {/* Asks (sell orders, red) */}
      <div className="flex-1 flex flex-col justify-center">
        <div className="flex flex-col-reverse">
          {book.asks.map((level, i) => (
            <div key={`ask-${i}`} className="relative grid grid-cols-3 gap-2 px-3 py-0.5 text-xs">
              <div
                className="absolute right-0 top-0 bottom-0 bg-red-market/10"
                style={{ width: `${(parseFloat(level.total) / maxTotal) * 100}%` }}
              />
              <span className="relative text-red-market font-mono text-right order-1">{level.price}</span>
              <span className="relative text-gray-400 font-mono text-right order-2">{level.amount}</span>
              <span className="relative text-gray-500 font-mono text-right order-3">{level.total}</span>
            </div>
          ))}
        </div>

        {/* Spread */}
        <div className="px-3 py-2 text-center border-y border-gray-800">
          <span className="text-sm font-mono font-bold">
            {book.asks[0].price}
          </span>
          <span className="text-xs text-gray-500 ml-2">
            Spread: {(parseFloat(book.asks[0].price) - parseFloat(book.bids[0].price)).toFixed(2)}
          </span>
        </div>

        {/* Bids (buy orders, green) */}
        {book.bids.map((level, i) => (
          <div key={`bid-${i}`} className="relative grid grid-cols-3 gap-2 px-3 py-0.5 text-xs">
            <div
              className="absolute right-0 top-0 bottom-0 bg-green-market/10"
              style={{ width: `${(parseFloat(level.total) / maxTotal) * 100}%` }}
            />
            <span className="relative text-green-market font-mono text-right order-1">{level.price}</span>
            <span className="relative text-gray-400 font-mono text-right order-2">{level.amount}</span>
            <span className="relative text-gray-500 font-mono text-right order-3">{level.total}</span>
          </div>
        ))}
      </div>
    </div>
  );
}
