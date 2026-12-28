/** FontAwesome 图标薄封装（与原型同源 class） */
export const Bolt = () => <i className="fa-solid fa-bolt" style={{ color: 'var(--primary)' }} />;
export const GaugeHigh = () => <i className="fa-solid fa-gauge-high" style={{ width: 16, textAlign: 'center' }} />;
export const KeySolid = () => <i className="fa-solid fa-key" style={{ width: 16, textAlign: 'center' }} />;
export const Server = () => <i className="fa-solid fa-server" style={{ width: 16, textAlign: 'center' }} />;
export const Building = () => <i className="fa-solid fa-building" style={{ width: 16, textAlign: 'center' }} />;
export const DiagramProject = () => <i className="fa-solid fa-diagram-project" style={{ width: 16, textAlign: 'center' }} />;
export const ClockRotateLeft = () => <i className="fa-solid fa-clock-rotate-left" style={{ width: 16, textAlign: 'center' }} />;
export const ChartPie = () => <i className="fa-solid fa-chart-pie" style={{ width: 16, textAlign: 'center' }} />;
export const Terminal = () => <i className="fa-solid fa-terminal" style={{ width: 16, textAlign: 'center' }} />;
export const Bell = () => <i className="fa-solid fa-bell" style={{ width: 16, textAlign: 'center' }} />;
export const ClipboardCheck = () => <i className="fa-solid fa-clipboard-check" style={{ width: 16, textAlign: 'center' }} />;
export const ShieldHalved = () => <i className="fa-solid fa-shield-halved" style={{ width: 16, textAlign: 'center' }} />;
export const RightFromBracket = () => <i className="fa-solid fa-right-from-bracket" />;
export const UserGroup = () => <i className="fa-solid fa-users" style={{ width: 16, textAlign: 'center' }} />;
export const IdCard = () => <i className="fa-solid fa-id-card" style={{ width: 16, textAlign: 'center' }} />;

export type DotState = 'online' | 'blacklist' | 'disabled' | 'unconfigured';
/** 渠道状态灯（tokens.css 动效：呼吸绿/闪烁红/灰/黄） */
export const StatusDot = ({ state }: { state: DotState }) => <span className={`dot dot-${state}`} />;
