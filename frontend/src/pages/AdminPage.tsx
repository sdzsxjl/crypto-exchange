import { useState } from 'react';
import { useAuthStore } from '../stores/authStore';
import {
  Users, FileText, Shield, BarChart3, Settings, TrendingUp,
  AlertTriangle, Activity, Download, Search
} from 'lucide-react';

// Mock data for admin dashboard
const MOCK_STATS = {
  totalUsers: 15820,
  activeUsers24h: 3421,
  totalOrders24h: 125430,
  totalVolume24h: '$45,230,000',
  pendingWithdrawals: 23,
  pendingKyc: 156,
  systemStatus: 'HEALTHY',
  uptime: '15d 7h 32m',
};

const MOCK_USERS = [
  { id: 1001, email: 'alice@example.com', kycLevel: 'ADVANCED', status: 'ACTIVE', balance: '$125,000', registeredAt: '2025-07-03' },
  { id: 1002, email: 'bob@example.com', kycLevel: 'BASIC', status: 'ACTIVE', balance: '$45,000', registeredAt: '2025-07-05' },
  { id: 1003, email: 'user@test.com', kycLevel: 'NONE', status: 'FROZEN', balance: '$0', registeredAt: '2025-07-10' },
];

const MOCK_WITHDRAWALS = [
  { id: 1, user: 'alice@example.com', currency: 'BTC', amount: '0.5', address: 'bc1q...5mdq', status: 'PENDING', time: '2025-07-18 10:30' },
  { id: 2, user: 'bob@example.com', currency: 'USDT', amount: '5000', address: '0x742d...b0', status: 'PENDING', time: '2025-07-18 11:15' },
];

type Tab = 'dashboard' | 'users' | 'kyc' | 'withdrawals' | 'trading-pairs' | 'risk' | 'system';

export default function AdminPage() {
  const [activeTab, setActiveTab] = useState<Tab>('dashboard');
  const [searchTerm, setSearchTerm] = useState('');

  const tabs: { key: Tab; label: string; icon: JSX.Element }[] = [
    { key: 'dashboard', label: '仪表盘', icon: <BarChart3 size={14} /> },
    { key: 'users', label: '用户管理', icon: <Users size={14} /> },
    { key: 'kyc', label: 'KYC审核', icon: <Shield size={14} /> },
    { key: 'withdrawals', label: '提现审批', icon: <Download size={14} /> },
    { key: 'trading-pairs', label: '交易对配置', icon: <TrendingUp size={14} /> },
    { key: 'risk', label: '风控事件', icon: <AlertTriangle size={14} /> },
    { key: 'system', label: '系统监控', icon: <Activity size={14} /> },
  ];

  return (
    <div className="flex h-[calc(100vh-120px)]">
      {/* Sidebar */}
      <div className="w-48 bg-gray-900 border-r border-gray-800 flex flex-col">
        <div className="px-4 py-3 border-b border-gray-800">
          <h2 className="text-sm font-bold">管理后台</h2>
        </div>
        <nav className="flex-1 py-2">
          {tabs.map((tab) => (
            <button
              key={tab.key}
              onClick={() => setActiveTab(tab.key)}
              className={`w-full flex items-center gap-2 px-4 py-2 text-xs transition-colors ${
                activeTab === tab.key
                  ? 'bg-primary-600/20 text-primary-400 border-r-2 border-primary-500'
                  : 'text-gray-400 hover:text-white'
              }`}
            >
              {tab.icon}
              {tab.label}
            </button>
          ))}
        </nav>
      </div>

      {/* Main content */}
      <div className="flex-1 overflow-y-auto p-6">
        {activeTab === 'dashboard' && <DashboardPanel stats={MOCK_STATS} />}
        {activeTab === 'users' && <UsersPanel users={MOCK_USERS} search={searchTerm} onSearch={setSearchTerm} />}
        {activeTab === 'withdrawals' && <WithdrawalsPanel withdrawals={MOCK_WITHDRAWALS} />}
        {activeTab === 'kyc' && <KycPanel />}
        {activeTab === 'trading-pairs' && <TradingPairsPanel />}
        {activeTab === 'risk' && <RiskPanel />}
        {activeTab === 'system' && <SystemPanel stats={MOCK_STATS} />}
      </div>
    </div>
  );
}

function DashboardPanel({ stats }: { stats: typeof MOCK_STATS }) {
  const cards = [
    { label: '注册用户', value: stats.totalUsers.toLocaleString(), color: 'text-blue-400' },
    { label: '24h活跃', value: stats.activeUsers24h.toLocaleString(), color: 'text-green-400' },
    { label: '24h订单', value: stats.totalOrders24h.toLocaleString(), color: 'text-yellow-400' },
    { label: '24h成交额', value: stats.totalVolume24h, color: 'text-purple-400' },
  ];

  return (
    <div>
      <h3 className="text-lg font-bold mb-4">系统仪表盘</h3>
      <div className="grid grid-cols-4 gap-4 mb-6">
        {cards.map((card) => (
          <div key={card.label} className="card">
            <div className="text-xs text-gray-500 mb-1">{card.label}</div>
            <div className={`text-xl font-bold font-mono ${card.color}`}>{card.value}</div>
          </div>
        ))}
      </div>

      <div className="grid grid-cols-2 gap-4">
        <div className="card">
          <h4 className="text-sm font-medium mb-3">待处理事项</h4>
          <div className="space-y-2 text-sm">
            <div className="flex justify-between">
              <span className="text-gray-400">待审批提现</span>
              <span className="text-yellow-400 font-mono">{stats.pendingWithdrawals}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-gray-400">待审核KYC</span>
              <span className="text-yellow-400 font-mono">{stats.pendingKyc}</span>
            </div>
          </div>
        </div>
        <div className="card">
          <h4 className="text-sm font-medium mb-3">系统状态</h4>
          <div className="space-y-2 text-sm">
            <div className="flex justify-between">
              <span className="text-gray-400">状态</span>
              <span className="text-green-market">{stats.systemStatus}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-gray-400">运行时间</span>
              <span className="font-mono">{stats.uptime}</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function UsersPanel({ users, search, onSearch }: { users: any[]; search: string; onSearch: (s: string) => void }) {
  return (
    <div>
      <div className="flex justify-between items-center mb-4">
        <h3 className="text-lg font-bold">用户管理</h3>
        <div className="relative">
          <Search size={14} className="absolute left-2 top-1/2 -translate-y-1/2 text-gray-500" />
          <input type="text" value={search} onChange={(e) => onSearch(e.target.value)}
            className="input-field pl-7 text-sm w-64" placeholder="搜索用户..." />
        </div>
      </div>

      <div className="card overflow-hidden">
        <div className="grid grid-cols-6 gap-4 px-4 py-2 text-xs text-gray-500 border-b border-gray-800">
          <span>ID</span><span>邮箱</span><span>KYC等级</span><span>状态</span><span>余额</span><span>操作</span>
        </div>
        {users.map((user) => (
          <div key={user.id} className="grid grid-cols-6 gap-4 px-4 py-3 text-sm border-b border-gray-800/50 hover:bg-gray-800/30 items-center">
            <span className="font-mono">{user.id}</span>
            <span>{user.email}</span>
            <span className={`text-xs px-1.5 py-0.5 rounded ${
              user.kycLevel === 'ADVANCED' ? 'bg-green-market/20 text-green-market' :
              user.kycLevel === 'BASIC' ? 'bg-yellow-400/20 text-yellow-400' : 'bg-gray-700/50 text-gray-500'
            }`}>{user.kycLevel}</span>
            <span className={user.status === 'ACTIVE' ? 'text-green-market' : 'text-red-market'}>{user.status}</span>
            <span className="font-mono">{user.balance}</span>
            <div className="flex gap-1">
              <button className="text-xs px-2 py-0.5 rounded bg-gray-700 hover:bg-gray-600">详情</button>
              {user.status === 'ACTIVE' ? (
                <button className="text-xs px-2 py-0.5 rounded bg-red-500/20 text-red-400 hover:bg-red-500/30">冻结</button>
              ) : (
                <button className="text-xs px-2 py-0.5 rounded bg-green-market/20 text-green-market hover:bg-green-market/30">解冻</button>
              )}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

function WithdrawalsPanel({ withdrawals }: { withdrawals: any[] }) {
  return (
    <div>
      <h3 className="text-lg font-bold mb-4">提现审批</h3>
      <div className="card overflow-hidden">
        <div className="grid grid-cols-6 gap-4 px-4 py-2 text-xs text-gray-500 border-b border-gray-800">
          <span>ID</span><span>用户</span><span>币种</span><span>金额</span><span>时间</span><span>操作</span>
        </div>
        {withdrawals.map((w) => (
          <div key={w.id} className="grid grid-cols-6 gap-4 px-4 py-3 text-sm border-b border-gray-800/50 items-center">
            <span className="font-mono">{w.id}</span>
            <span>{w.user}</span>
            <span className="font-mono">{w.currency}</span>
            <span className="font-mono">{w.amount} {w.currency}</span>
            <span className="text-xs text-gray-500">{w.time}</span>
            <div className="flex gap-1">
              <button className="text-xs px-2 py-0.5 rounded bg-green-market/20 text-green-market hover:bg-green-market/30">通过</button>
              <button className="text-xs px-2 py-0.5 rounded bg-red-500/20 text-red-400 hover:bg-red-500/30">拒绝</button>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

function KycPanel() {
  return (
    <div>
      <h3 className="text-lg font-bold mb-4">KYC 审核队列</h3>
      <div className="card p-8 text-center text-gray-500 text-sm">暂无待审核的KYC申请</div>
    </div>
  );
}

function TradingPairsPanel() {
  return (
    <div>
      <h3 className="text-lg font-bold mb-4">交易对配置</h3>
      <div className="card overflow-hidden">
        <div className="grid grid-cols-7 gap-4 px-4 py-2 text-xs text-gray-500 border-b border-gray-800">
          <span>交易对</span><span>最小数量</span><span>最小金额</span><span>Maker费率</span><span>Taker费率</span><span>状态</span><span>操作</span>
        </div>
        {['BTCUSDT', 'ETHUSDT', 'BNBUSDT'].map((s) => (
          <div key={s} className="grid grid-cols-7 gap-4 px-4 py-3 text-sm border-b border-gray-800/50 items-center">
            <span className="font-medium">{s}</span>
            <span className="font-mono">0.00001</span>
            <span className="font-mono">10 USDT</span>
            <span className="font-mono">0.10%</span>
            <span className="font-mono">0.10%</span>
            <span className="text-green-market">ACTIVE</span>
            <button className="text-xs px-2 py-0.5 rounded bg-gray-700 hover:bg-gray-600">编辑</button>
          </div>
        ))}
      </div>
    </div>
  );
}

function RiskPanel() {
  return (
    <div>
      <h3 className="text-lg font-bold mb-4">风控事件</h3>
      <div className="card p-8 text-center text-gray-500 text-sm">暂无异常风控事件</div>
    </div>
  );
}

function SystemPanel({ stats }: { stats: typeof MOCK_STATS }) {
  return (
    <div>
      <h3 className="text-lg font-bold mb-4">系统监控</h3>
      <div className="grid grid-cols-3 gap-4 mb-4">
        <div className="card">
          <div className="text-xs text-gray-500 mb-1">CPU使用率</div>
          <div className="text-2xl font-bold text-green-market">34%</div>
        </div>
        <div className="card">
          <div className="text-xs text-gray-500 mb-1">内存使用</div>
          <div className="text-2xl font-bold text-yellow-400">62%</div>
        </div>
        <div className="card">
          <div className="text-xs text-gray-500 mb-1">活跃连接数</div>
          <div className="text-2xl font-bold text-blue-400">1,234</div>
        </div>
      </div>
      <div className="card">
        <h4 className="text-sm font-medium mb-3">服务状态</h4>
        {['user-service', 'wallet-service', 'spot-trading', 'matching-engine', 'market-data', 'contract-trading'].map((svc) => (
          <div key={svc} className="flex justify-between py-2 border-b border-gray-800/50 text-sm">
            <span>{svc}</span>
            <span className="text-green-market flex items-center gap-1">
              <span className="w-2 h-2 rounded-full bg-green-market" /> UP
            </span>
          </div>
        ))}
      </div>
    </div>
  );
}
