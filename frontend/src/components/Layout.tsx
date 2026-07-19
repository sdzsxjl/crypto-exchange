import { Outlet, Link, useNavigate } from 'react-router-dom';
import { useAuthStore } from '../stores/authStore';
import {
  TrendingUp,
  Wallet,
  LogIn,
  UserPlus,
  LogOut,
  User,
  Shield,
} from 'lucide-react';

export default function Layout() {
  const { isAuthenticated, user, logout } = useAuthStore();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  return (
    <div className="min-h-screen flex flex-col">
      {/* Header */}
      <header className="bg-gray-900 border-b border-gray-800 px-4 py-3">
        <div className="max-w-[1920px] mx-auto flex items-center justify-between">
          {/* Logo + Nav */}
          <div className="flex items-center gap-8">
            <Link to="/market" className="text-xl font-bold text-primary-400">
              CryptoExchange
            </Link>
            <nav className="flex items-center gap-4">
              <Link
                to="/market"
                className="text-sm text-gray-400 hover:text-white transition-colors flex items-center gap-1.5"
              >
                <TrendingUp size={16} />
                行情
              </Link>
              {isAuthenticated && (
                <>
                  <Link
                    to="/assets"
                    className="text-sm text-gray-400 hover:text-white transition-colors flex items-center gap-1.5"
                  >
                    <Wallet size={16} />
                    资产
                  </Link>
                  <Link
                    to="/admin"
                    className="text-sm text-gray-400 hover:text-white transition-colors flex items-center gap-1.5"
                  >
                    <Shield size={16} />
                    管理
                  </Link>
                </>
              )}
            </nav>
          </div>

          {/* User actions */}
          <div className="flex items-center gap-3">
            {isAuthenticated ? (
              <>
                <span className="text-sm text-gray-400">
                  <User size={14} className="inline mr-1" />
                  {user?.email}
                </span>
                <button
                  onClick={handleLogout}
                  className="btn-outline text-sm flex items-center gap-1 py-1.5"
                >
                  <LogOut size={14} />
                  退出
                </button>
              </>
            ) : (
              <>
                <Link to="/login" className="btn-outline text-sm flex items-center gap-1 py-1.5">
                  <LogIn size={14} />
                  登录
                </Link>
                <Link to="/register" className="btn-primary text-sm flex items-center gap-1 py-1.5">
                  <UserPlus size={14} />
                  注册
                </Link>
              </>
            )}
          </div>
        </div>
      </header>

      {/* Main content */}
      <main className="flex-1">
        <Outlet />
      </main>

      {/* Footer */}
      <footer className="bg-gray-900 border-t border-gray-800 px-4 py-3 text-center text-xs text-gray-600">
        © 2024 CryptoExchange. All rights reserved. This is a demo platform.
      </footer>
    </div>
  );
}
