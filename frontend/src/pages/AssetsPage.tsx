import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { walletApi } from '../services/api';
import type { WalletBalance } from '../types/api';
import { Wallet, ArrowDown, ArrowUp, ArrowLeftRight } from 'lucide-react';

// Mock data
const MOCK_BALANCES: WalletBalance[] = [
  { currency: 'BTC', currencyId: 1, walletType: 'SPOT', balance: '1.23500000', frozenBalance: '0.00000000', availableBalance: '1.23500000' },
  { currency: 'ETH', currencyId: 2, walletType: 'SPOT', balance: '15.50000000', frozenBalance: '0.10000000', availableBalance: '15.40000000' },
  { currency: 'USDT', currencyId: 3, walletType: 'SPOT', balance: '50000.00000000', frozenBalance: '0.00000000', availableBalance: '50000.00000000' },
  { currency: 'BNB', currencyId: 4, walletType: 'SPOT', balance: '8.20000000', frozenBalance: '0.00000000', availableBalance: '8.20000000' },
];

export default function AssetsPage() {
  const [balances, setBalances] = useState<WalletBalance[]>(MOCK_BALANCES);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    const fetchBalances = async () => {
      setLoading(true);
      try {
        const res = await walletApi.getBalances();
        if (res.data.data && res.data.data.length > 0) {
          setBalances(res.data.data);
        }
      } catch {
        // Use mock data
      }
      setLoading(false);
    };
    fetchBalances();
  }, []);

  const totalUsdtValue = 50000 + 1.235 * 43250 + 15.5 * 2300 + 8.2 * 310; // Rough estimate

  return (
    <div className="max-w-6xl mx-auto px-4 py-6">
      <h1 className="text-2xl font-bold mb-4">Assets</h1>

      {/* Total estimation */}
      <div className="card mb-6">
        <div className="flex items-center gap-3 mb-3">
          <Wallet size={20} className="text-primary-400" />
          <span className="text-gray-400 text-sm">Total Estimated Value</span>
        </div>
        <span className="text-3xl font-bold font-mono">
          ≈ {totalUsdtValue.toLocaleString()} USDT
        </span>
      </div>

      {/* Balance list */}
      <div className="card overflow-hidden">
        <div className="grid grid-cols-[2fr_1fr_1fr_1fr_1fr] gap-4 px-4 py-3 text-xs text-gray-500 border-b border-gray-800">
          <span>Currency</span>
          <span className="text-right">Total</span>
          <span className="text-right">Available</span>
          <span className="text-right">Frozen</span>
          <span className="text-right">Actions</span>
        </div>

        {loading ? (
          <div className="p-8 text-center text-gray-500">Loading...</div>
        ) : (
          balances.map((b) => (
            <div
              key={b.currency}
              className="grid grid-cols-[2fr_1fr_1fr_1fr_1fr] gap-4 px-4 py-3 text-sm border-b border-gray-800/50 hover:bg-gray-800/30"
            >
              <span className="font-medium">{b.currency}</span>
              <span className="text-right font-mono">{b.balance}</span>
              <span className="text-right font-mono">{b.availableBalance}</span>
              <span className="text-right font-mono text-gray-500">
                {b.frozenBalance === '0.00000000' ? '--' : b.frozenBalance}
              </span>
              <span className="text-right flex gap-1 justify-end">
                <Link
                  to={`/assets/deposit/${b.currency}`}
                  className="p-1 rounded hover:bg-gray-700 text-green-market transition-colors"
                  title="Deposit"
                >
                  <ArrowDown size={14} />
                </Link>
                <Link
                  to={`/assets/withdrawal/${b.currency}`}
                  className="p-1 rounded hover:bg-gray-700 text-red-market transition-colors"
                  title="Withdraw"
                >
                  <ArrowUp size={14} />
                </Link>
              </span>
            </div>
          ))
        )}
      </div>
    </div>
  );
}
