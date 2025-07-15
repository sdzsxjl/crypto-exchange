import { useState } from 'react';
import { spotApi } from '../services/api';

interface Props {
  symbol: string;
}

export default function OrderForm({ symbol }: Props) {
  const [side, setSide] = useState<'BUY' | 'SELL'>('BUY');
  const [type, setType] = useState<'LIMIT' | 'MARKET'>('LIMIT');
  const [price, setPrice] = useState('');
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');

  const handleSubmit = async () => {
    setError('');
    if (!amount) {
      setError('Please enter amount');
      return;
    }
    if (type === 'LIMIT' && !price) {
      setError('Please enter price');
      return;
    }

    try {
      await spotApi.placeOrder({
        symbol,
        side,
        type,
        price: type === 'LIMIT' ? price : undefined,
        quantity: amount,
      });
      // Clear form on success
      setAmount('');
    } catch (err: any) {
      setError(err.response?.data?.msg || 'Order failed');
    }
  };

  const estimatedTotal = type === 'LIMIT' && price && amount
    ? (parseFloat(price) * parseFloat(amount)).toFixed(2)
    : '--';

  return (
    <div className="p-3 border-b border-gray-800">
      {/* Side toggle */}
      <div className="flex mb-3">
        <button
          onClick={() => setSide('BUY')}
          className={`flex-1 py-1.5 text-sm font-medium rounded-l-lg transition-colors ${
            side === 'BUY'
              ? 'bg-green-market text-white'
              : 'bg-gray-800 text-gray-400'
          }`}
        >
          Buy
        </button>
        <button
          onClick={() => setSide('SELL')}
          className={`flex-1 py-1.5 text-sm font-medium rounded-r-lg transition-colors ${
            side === 'SELL'
              ? 'bg-red-market text-white'
              : 'bg-gray-800 text-gray-400'
          }`}
        >
          Sell
        </button>
      </div>

      {/* Order type */}
      <div className="flex gap-1 mb-3">
        <button
          onClick={() => setType('LIMIT')}
          className={`flex-1 py-1 text-xs rounded ${
            type === 'LIMIT' ? 'bg-gray-700 text-white' : 'text-gray-500'
          }`}
        >
          Limit
        </button>
        <button
          onClick={() => setType('MARKET')}
          className={`flex-1 py-1 text-xs rounded ${
            type === 'MARKET' ? 'bg-gray-700 text-white' : 'text-gray-500'
          }`}
        >
          Market
        </button>
      </div>

      {/* Price input */}
      {type === 'LIMIT' && (
        <div className="mb-2">
          <label className="text-xs text-gray-500 mb-0.5 block">Price</label>
          <div className="relative">
            <input
              type="number"
              value={price}
              onChange={(e) => setPrice(e.target.value)}
              className="input-field w-full text-sm pr-8"
              placeholder="0.00"
              step="0.01"
            />
            <span className="absolute right-2 top-1/2 -translate-y-1/2 text-xs text-gray-600">USDT</span>
          </div>
        </div>
      )}

      {/* Amount input */}
      <div className="mb-2">
        <label className="text-xs text-gray-500 mb-0.5 block">Amount</label>
        <div className="relative">
          <input
            type="number"
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
            className="input-field w-full text-sm pr-8"
            placeholder="0.00"
            step="0.00001"
          />
          <span className="absolute right-2 top-1/2 -translate-y-1/2 text-xs text-gray-600">
            {symbol?.replace('USDT', '') || 'BTC'}
          </span>
        </div>
      </div>

      {/* Estimated total */}
      {type === 'LIMIT' && (
        <div className="mb-3 flex justify-between text-xs">
          <span className="text-gray-500">Est. Total</span>
          <span className="font-mono">{estimatedTotal} USDT</span>
        </div>
      )}

      {/* Error */}
      {error && (
        <div className="mb-2 text-xs text-red-400">{error}</div>
      )}

      {/* Submit */}
      <button
        onClick={handleSubmit}
        className={`w-full py-2 text-sm font-medium rounded-lg ${
          side === 'BUY'
            ? 'bg-green-market hover:bg-green-market/80'
            : 'bg-red-market hover:bg-red-market/80'
        } text-white transition-colors`}
      >
        {side === 'BUY' ? 'Buy' : 'Sell'} {symbol?.replace('USDT', '') || ''}
      </button>
    </div>
  );
}
