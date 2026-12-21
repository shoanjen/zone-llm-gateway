import { create } from 'zustand';

export interface MeProfile {
  uid: number; username: string; name?: string | null; globalRole?: string | null;
  teams?: Array<{ teamId: number; teamName: string; teamRole: string }>;
}
interface AuthState {
  token: string | null;
  username: string | null;
  me: MeProfile | null;
  setMe: (me: MeProfile) => void;
  login: (token: string, username: string) => void;
  logout: () => void;
}

export const useAuth = create<AuthState>((set) => ({
  token: localStorage.getItem('gw_token'),
  username: localStorage.getItem('gw_username'),
  me: null,
  setMe: (me) => set({ me }),
  login: (token, username) => {
    localStorage.setItem('gw_token', token);
    localStorage.setItem('gw_username', username);
    set({ token, username });
  },
  logout: () => {
    localStorage.removeItem('gw_token');
    localStorage.removeItem('gw_username');
    set({ token: null, username: null, me: null });
  },
}));
