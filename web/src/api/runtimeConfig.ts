/**
 * 控制台运行时配置（批 1 开源适配）：启动时经 GET /api/console/v1/config 拉取一次，
 * 免去构建期把部署环境相关值（签名密钥/日志平台地址）打进前端产物。
 * 拉取失败/超时静默回退构建期缺省（VITE 变量/开发默认），渲染不阻塞、不白屏。
 */
import { setSignSecret } from './sign';

export interface ConsoleConfig {
  signSecret: string;
  logPlatformUrl: string;
}

/** 日志平台检索台地址；未下发为 null（控制台不显示对应卡片） */
let logPlatformUrl: string | null = null;

/** 应用一份运行时配置（fetchConsoleConfig 内部调用；测试经 resetRuntimeConfigForTest 复位） */
export function applyConsoleConfig(cfg: Pick<ConsoleConfig, 'signSecret' | 'logPlatformUrl'>): void {
  setSignSecret(cfg.signSecret);
  logPlatformUrl = cfg.logPlatformUrl && cfg.logPlatformUrl.length > 0 ? cfg.logPlatformUrl : null;
}

/** 读取日志平台地址（未下发为 null） */
export function getLogPlatformUrl(): string | null {
  return logPlatformUrl;
}

/** 复位运行时态（仅测试使用） */
export function resetRuntimeConfigForTest(): void {
  logPlatformUrl = null;
}

/** 拉取并应用运行时配置：任何失败（超时/非 200/坏载荷）不改现状、不抛异常 */
export async function fetchConsoleConfig(): Promise<void> {
  try {
    const resp = await Promise.race([
      fetch('/api/console/v1/config'),
      new Promise<Response>((_, reject) => setTimeout(() => reject(new Error('timeout')), 800)),
    ]);
    if (!resp || !resp.ok) return;
    const body = (await resp.json()) as { success?: boolean; data?: ConsoleConfig };
    if (!body?.data || typeof body.data.signSecret !== 'string') return;
    applyConsoleConfig({
      signSecret: body.data.signSecret,
      logPlatformUrl: typeof body.data.logPlatformUrl === 'string' ? body.data.logPlatformUrl : '',
    });
  } catch {
    // 后端未起/纯静态托管：保持构建期缺省
  }
}
