import { Routes, Route, Navigate } from 'react-router-dom';
import Shell from './components/Shell';
import Login from './pages/Login';
import LoginCallback from './pages/LoginCallback';
import Dashboard from './pages/Dashboard';
import Apps from './pages/Apps';
import Channels from './pages/Channels';
import Providers from './pages/Providers';
import RoutePages from './pages/Routes';
import Members from './pages/Members';
import IdentitySources from './pages/IdentitySources';
import Setup from './pages/Setup';
import Portal from './pages/Portal';
import Stats from './pages/Stats';
import Approvals from './pages/Approvals';
import Audit from './pages/Audit';
import Playground from './pages/Playground';
import { useAuth } from './stores/auth';

function RequireAuth({ children }: { children: React.ReactElement }) {
  const token = useAuth((s) => s.token);
  return token ? children : <Navigate to="/login" replace />;
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/login/callback" element={<LoginCallback />} />
        <Route path="/setup" element={<Setup />} />
      <Route element={<RequireAuth children={<Shell />} />} >
        <Route path="/" element={<Navigate to="/dashboard" replace />} />
        <Route path="/dashboard" element={<Dashboard />} />
        <Route path="/apps" element={<Apps />} />
        <Route path="/channels" element={<Channels />} />
        <Route path="/providers" element={<Providers />} />
        <Route path="/routes" element={<RoutePages />} />
        <Route path="/stats" element={<Stats />} />
        <Route path="/approvals" element={<Approvals />} />
        <Route path="/audit" element={<Audit />} />
        <Route path="/members" element={<Members />} />
        <Route path="/identity-sources" element={<IdentitySources />} />
        <Route path="/portal" element={<Portal />} />
        <Route path="/playground" element={<Playground />} />
      </Route>
      <Route path="*" element={<Navigate to="/dashboard" replace />} />
    </Routes>
  );
}
