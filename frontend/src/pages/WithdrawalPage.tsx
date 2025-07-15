import { useState } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { walletApi } from '../services/api';
import { AlertCircle } from 'lucide-react';

export default function WithdrawalPage() {
  const { currency } = useParams<{ currency: string }>();
  const navigate = useNavigate();
  const [address, setAddress] = useState('');
  const [amount, setAmount] = useState('');
  const [twoFACode, setTwoFACode] = useState('');
  const [error, setError] = useState('');
  const [success, setSuccess] = useState(false);
  const [loading, setLoading] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');

    if (!address || !amount) {
      setError('Please fill all required fields');
      return;
    }

    setLoading(true);
    try {
      await walletApi.withdraw({
        currency: currency || 'USDT',
        address,
        amount,
      });
      setSuccess(true);
    } catch (err: any) {
      setError(err.response?.data?.msg || 'Withdrawal failed');
    }
    setLoading(false);
  };

  if (success) {
    return (
      <div className="max-w-lg mx-auto px-4 py-12 text-center">
        <div className="card">
          <CheckCircle size={48} className="mx-auto text-green-market mb-4" />
          <h2 className="text-xl font-bold mb-2">Withdrawal Submitted</h2>
          <p className="text-gray-400 mb-4">
            Your withdrawal of {amount} {currency} has been submitted for processing.
          </p>
          <button onClick={() => navigate('/assets')} className="btn-primary">
            Back to Assets
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-lg mx-auto px-4 py-8">
      <h1 className="text-2xl font-bold mb-6">Withdraw {currency}</h1>

      <div className="card">
        {error && (
          <div className="bg-red-500/10 border border-red-500/30 rounded-lg p-3 mb-4 flex items-center gap-2 text-red-400 text-sm">
            <AlertCircle size={16} />{error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="text-sm text-gray-400 mb-1 block">Network</label>
            <select className="input-field w-full">
              {currency === 'BTC' && <option>Bitcoin (BTC)</option>}
              {currency === 'ETH' && <option>Ethereum (ERC20)</option>}
              {(currency === 'USDT' || currency === 'BNB') && (
                <>
                  <option>Ethereum (ERC20)</option>
                  <option>BNB Smart Chain (BEP20)</option>
                  <option>Tron (TRC20)</option>
                </>
              )}
            </select>
          </div>

          <div>
            <label className="text-sm text-gray-400 mb-1 block">Receiving Address *</label>
            <input
              type="text"
              value={address}
              onChange={(e) => setAddress(e.target.value)}
              className="input-field w-full font-mono text-sm"
              placeholder="Enter wallet address"
            />
          </div>

          <div>
            <label className="text-sm text-gray-400 mb-1 block">Amount *</label>
            <div className="relative">
              <input
                type="number"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                className="input-field w-full pr-12"
                placeholder="0.00"
                step="0.00000001"
              />
              <span className="absolute right-3 top-1/2 -translate-y-1/2 text-sm text-gray-500">{currency}</span>
            </div>
          </div>

          <div>
            <label className="text-sm text-gray-400 mb-1 block">Fee</label>
            <div className="input-field w-full text-gray-400 text-sm">
              {currency === 'BTC' ? '0.0005 BTC' : currency === 'ETH' ? '0.005 ETH' : '1 USDT'}
            </div>
          </div>

          <div>
            <label className="text-sm text-gray-400 mb-1 block">You will receive</label>
            <div className="input-field w-full font-mono">
              {amount ? (
                (parseFloat(amount) - (currency === 'BTC' ? 0.0005 : currency === 'ETH' ? 0.005 : 1)).toFixed(8)
              ) : '--'} {currency}
            </div>
          </div>

          <div>
            <label className="text-sm text-gray-400 mb-1 block">2FA Code *</label>
            <input
              type="text"
              value={twoFACode}
              onChange={(e) => setTwoFACode(e.target.value)}
              className="input-field w-full"
              placeholder="000000"
              maxLength={6}
            />
          </div>

          <button
            type="submit"
            disabled={loading}
            className="btn-danger w-full py-2.5"
          >
            {loading ? 'Processing...' : 'Withdraw'}
          </button>
        </form>
      </div>
    </div>
  );
}

function CheckCircle(props: { size?: number; className?: string }) {
  const { size = 24, className } = props;
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className={className}>
      <path d="M22 11.08V12a10 10 0 1 1-5.93-9.14" />
      <polyline points="22 4 12 14.01 9 11.01" />
    </svg>
  );
}
