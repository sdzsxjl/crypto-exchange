import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { walletApi } from '../services/api';
import { Copy, Check } from 'lucide-react';

export default function DepositPage() {
  const { currency } = useParams<{ currency: string }>();
  const [address, setAddress] = useState('');
  const [copied, setCopied] = useState(false);

  // Mock address
  const mockAddresses: Record<string, string> = {
    BTC: 'bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq',
    ETH: '0x742d35Cc6634C0532925a3b844Bc9e7595f0bEb0',
    USDT: '0x742d35Cc6634C0532925a3b844Bc9e7595f0bEb0',
    BNB: '0x742d35Cc6634C0532925a3b844Bc9e7595f0bEb0',
  };

  useState(() => {
    const fetchAddress = async () => {
      try {
        const res = await walletApi.getDepositAddress(currency || 'USDT');
        setAddress(res.data.data?.address || '');
      } catch {
        setAddress(mockAddresses[currency || 'USDT'] || mockAddresses.USDT);
      }
    };
    fetchAddress();
  });

  const handleCopy = () => {
    navigator.clipboard.writeText(address);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="max-w-2xl mx-auto px-4 py-8">
      <h1 className="text-2xl font-bold mb-6">Deposit {currency}</h1>

      <div className="card space-y-4">
        <div className="bg-yellow-500/10 border border-yellow-500/30 rounded-lg p-3 text-sm text-yellow-400">
          Please ensure you're depositing on the correct network. Sending funds on the wrong network will result in permanent loss.
        </div>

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
          <label className="text-sm text-gray-400 mb-1 block">Deposit Address</label>
          <div className="flex gap-2">
            <input
              type="text"
              value={address}
              readOnly
              className="input-field flex-1 text-sm font-mono"
            />
            <button onClick={handleCopy} className="btn-outline px-3 flex items-center gap-1">
              {copied ? <Check size={16} className="text-green-market" /> : <Copy size={16} />}
              {copied ? 'Copied' : 'Copy'}
            </button>
          </div>
        </div>

        <div className="bg-gray-800 p-4 rounded-lg flex items-center justify-center">
          {address && (
            <div className="text-center">
              <div className="bg-white p-3 rounded inline-block mb-2">
                {/* QR code placeholder */}
                <div className="w-40 h-40 bg-gray-300 flex items-center justify-center text-xs text-gray-500">
                  QR Code
                </div>
              </div>
              <p className="text-xs text-gray-500">Scan QR code to deposit</p>
            </div>
          )}
        </div>

        <div className="text-xs text-gray-500 space-y-1">
          <p>• Minimum deposit: 0.00000001 {currency}</p>
          <p>• Deposits require 2 network confirmations</p>
          <p>• Do not deposit NFTs or unsupported tokens</p>
        </div>
      </div>
    </div>
  );
}
