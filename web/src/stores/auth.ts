import { create } from 'zustand';

interface AuthState {
  token: string | null;
  username: string | null;
  login: (token: string, username: string) => void;
  logout: () => void;
}

export const useAuth = create<AuthState>((set) => ({
  token: localStorage.getItem('gw_token'),
  username: localStorage.getItem('gw_username'),
  login: (token, username) => {
    localStorage.setItem('gw_token', token);
    localStorage.setItem('gw_username', username);
    set({ token, username });
  },
  logout: () => {
    localStorage.removeItem('gw_token');
    localStorage.removeItem('gw_username');
    set({ token: null, username: null });
  },
}));
