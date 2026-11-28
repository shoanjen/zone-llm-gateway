/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Zone 接口签名共享密钥（与服务端 zone.middleware.security.sign.secret 下发同值） */
  readonly VITE_ZONE_SIGN_SECRET?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
