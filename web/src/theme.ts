import type { ThemeConfig } from 'antd';

/** antd 5 主题 → 映射 ZoneGateway 对齐版设计令牌（浅色 + indigo；与 tokens.css 同值） */
export const auroraTheme: ThemeConfig = {
  token: {
    colorPrimary: '#4F46E5',
    colorInfo: '#4F46E5',
    colorSuccess: '#059669',
    colorWarning: '#D97706',
    colorError: '#E11D48',
    colorBgBase: '#F8FAFC',
    colorBgContainer: '#FFFFFF',
    colorBgElevated: '#FFFFFF',
    colorBorder: '#E2E8F0',
    colorBorderSecondary: '#E2E8F0',
    colorText: '#0F172A',
    colorTextSecondary: '#475569',
    colorTextTertiary: '#94A3B8',
    colorTextPlaceholder: '#94A3B8',
    colorTextDisabled: '#94A3B8',
    colorTextQuaternary: '#94A3B8',
    borderRadius: 10,
    fontSize: 13,
    fontFamily:
      "-apple-system, BlinkMacSystemFont, 'SF Pro Text', 'Segoe UI', Roboto, 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', sans-serif",
  },
  components: {
    Layout: { siderBg: '#0F172A', headerBg: 'rgba(255,255,255,.85)', bodyBg: '#F8FAFC' },
    Table: {
      headerBg: '#FAFBFD',
      headerColor: '#94A3B8',
      rowHoverBg: '#F8FAFF',
      borderColor: '#F1F5F9',
      fontSize: 13,
      cellPaddingBlock: 12,
      cellPaddingInline: 16,
      headerSplitColor: 'transparent',
    },
    Modal: { contentBg: '#FFFFFF', headerBg: '#FFFFFF' },
    Drawer: { colorBgElevated: '#FFFFFF' },
    Menu: { darkItemBg: 'transparent' },
    Select: { optionSelectedBg: 'rgba(79,70,229,.08)', optionActiveBg: 'rgba(79,70,229,.04)' },
    Pagination: { itemSize: 30 },
    Tooltip: { colorBgSpotlight: '#0F172A' },
  },
};
