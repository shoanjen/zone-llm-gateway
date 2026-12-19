# Zone LLM Gateway

An open-source, team-oriented LLM gateway: **OpenAI-compatible data plane + admin console in one image**. Routing/failover, rate limits & quotas, usage metering and cost analytics out of the box.

- **100% OpenAI-compatible data plane**: `/v1/chat/completions` (sync + SSE streaming), `/v1/models`. Point any OpenAI SDK at the gateway and use `sk-llm-*` keys (Bearer).
- **Console**: apps & keys, providers/channels/models/routes (visual route canvas), live monitoring, usage stats, playground — served by the gateway jar itself at `/`.
- **Routing & failover**: alias → ranked channel candidates (priority/weight/degradation), first-frame-gated streaming failover, 429/402 blacklisting, channel health windows.
- **Governance**: per-app QPM, concurrency caps, daily/monthly token quotas; per-key route binding and app default routes.
- **Metering & observability**: one JSON access line per call (tokens, cost, per-hop failover attempts, latency, trace correlation) to stdout or a JSONL file — plug into any log pipeline (ELK/Loki/ClickHouse…).
- **Credential safety**: upstream provider keys never stored in the DB or logs (env-var reference or AES-GCM encrypted); data-plane keys stored as salted hashes only.

Stack: Java 21 · Spring Boot 3.5 · MyBatis-Plus · React 18 + Vite + antd 5. License: [Apache-2.0](LICENSE). The detailed docs are currently in Chinese — see [README.md](README.md).

## Quick start (Docker)

```bash
git clone https://github.com/shoanjen/zone-llm-gateway.git
cd zone-llm-gateway
cp .env.example .env   # fill MYSQL_ROOT_PASSWORD, LLM_GW_MASTER_KEY,
                       # LLM_GW_ADMIN_PASSWORD, ZONE_SIGN_SECRET
docker compose up -d
```

Open `http://localhost:8215` and log in with the admin credentials from `.env`. Set `LLM_GW_DEMO_SEED=true` (or call `POST /api/admin/v1/demo/import` after login) to import demo data — the demo channel uses a built-in mock upstream, so **no provider API key is needed** to try the playground (`demo-chat`).

## Quick start (jar)

```bash
cd web && pnpm install && pnpm build && cd ..    # bundle the console (optional)
cd server && mvn -pl zone-llm-gateway-bootstrap -am package -Pconsole -DskipTests
DB_URL='jdbc:mysql://…' DB_USER=… DB_PASSWORD=… REDIS_HOST=… \
LLM_GW_MASTER_KEY=… LLM_GW_ADMIN_PASSWORD=… ZONE_SIGN_SECRET=… SPRING_PROFILES_ACTIVE=prod \
java -jar server/zone-llm-gateway-bootstrap/target/zone-llm-gateway-bootstrap-1.0.0.jar
```

## Notes

- Interface overview and configuration keys: [README.md](README.md) (Chinese).
- Deployment guide (jar / Docker / reverse proxy / log pipeline): [docs/部署指南.md](docs/部署指南.md) (Chinese).
- Contributing: [CONTRIBUTING.md](CONTRIBUTING.md) · Security: [SECURITY.md](SECURITY.md)

## License

[Apache-2.0](LICENSE) © 2026 shoanjen
