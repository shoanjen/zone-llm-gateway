package com.zone.llmgateway.service.service.impl;

import com.zone.llmgateway.common.config.GatewayProperties;
import com.zone.llmgateway.domain.repository.ApiKeyRepository;
import com.zone.middleware.common.error.BusinessError;
import com.zone.llmgateway.domain.GatewayException;
import com.zone.middleware.common.exception.ZoneBusinessException;
import com.zone.middleware.log.ZoneLog;
import com.zone.llmgateway.domain.repository.AppRepository;
import com.zone.llmgateway.service.request.CodeSamplesQuery;
import com.zone.llmgateway.service.response.CodeSamplesRes;
import com.zone.llmgateway.service.service.CodeGenService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;


/**
 * 接入代码生成（FR-27 / spec admin-api R8/R9）：curl / Python / Node 三语言片段。
 */
@Service
@RequiredArgsConstructor
public class CodeGenServiceImpl implements CodeGenService {

    private final AppRepository appRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final GatewayProperties props;
    /** 生成接入代码：curl/Python/Node 三语言示例，密钥以占位符呈现（防泄露）。 */
    public CodeSamplesRes samples(CodeSamplesQuery query) {
        return guard("samples", () -> doSamples(query));
    }

    private CodeSamplesRes doSamples(CodeSamplesQuery query) {
        Long appId = query.getAppId();
        String keyId = query.getKeyId();
        appRepository.requireById(appId);
        // 取该应用首个启用密钥的展示前缀作占位（不回读明文）
        Long keyIdNum = parseKeyId(keyId);
        var key = keyIdNum != null
                ? apiKeyRepository.findById(keyIdNum).orElse(null)
                : apiKeyRepository.findFirstEnabledByApp(appId).orElse(null);
        String masked = key == null ? "sk-llm-<在控制台签发密钥>" : key.getKeyPrefix() + "…(完整密钥请重新签发或在签发时复制)";
        String base = props.getDataPlane().getPublicBaseUrl();

        String curl = String.format("""
                curl -s %s/chat/completions \\
                  -H "Content-Type: application/json" \\
                  -H "Authorization: Bearer %s" \\
                  -d '{
                    "model": "glm-4-flash",
                    "messages": [{"role":"user","content":"你好"}],
                    "stream": false
                  }'""", base, masked);
        String python = String.format("""
                from openai import OpenAI
                
                client = OpenAI(
                    base_url="%s",
                    api_key="%s",
                )
                
                resp = client.chat.completions.create(
                    model="glm-4-flash",
                    messages=[{"role": "user", "content": "你好"}],
                )
                print(resp.choices[0].message.content)""", base, masked);
        String node = String.format("""
                import OpenAI from "openai";
                
                const client = new OpenAI({
                  baseURL: "%s",
                  apiKey: "%s",
                });
                
                const resp = await client.chat.completions.create({
                  model: "glm-4-flash",
                  messages: [{ role: "user", content: "你好" }],
                });
                console.log(resp.choices[0].message.content);""", base, masked);
        return new CodeSamplesRes(curl, python, node);
    }

    /** 解析边界定码：keyId 格式非法 → BIZ-4001（禁 NumberFormatException 落 SYS-9999）。 */
    private Long parseKeyId(String keyId) {
        if (keyId == null || keyId.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(keyId.trim());
        } catch (NumberFormatException e) {
            throw new ZoneBusinessException(BusinessError.PARAM_INVALID, "keyId 须为数字: " + keyId);
        }
    }

    /** 未预期异常兜底：定码异常透传，其余留痕重抛（全局 advice SYS-9999 兜底；禁吞破坏状态一致性）。 */
    private <T> T guard(String method, java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (ZoneBusinessException | GatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            ZoneLog.error(getClass().getSimpleName(), method, "未预期异常: {}", e, e.getMessage());
            throw e;
        }
    }

    private void guardRun(String method, Runnable action) {
        guard(method, () -> {
            action.run();
            return null;
        });
    }
}
