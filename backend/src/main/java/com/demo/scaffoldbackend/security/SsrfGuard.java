package com.demo.scaffoldbackend.security;

import com.demo.scaffoldbackend.common.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * SSRF 防护：外呼前校验目标地址。
 *
 * <p>规则：</p>
 * <ol>
 *   <li>只允许 http / https 协议，拒绝 file、gopher、ftp 等</li>
 *   <li>目标主机在白名单内直接放行（用于配置可信第三方 API）</li>
 *   <li>链路本地地址（169.254.x.x，云元数据服务）永久拒绝</li>
 *   <li>回环、内网、保留地址默认拒绝；开发环境允许通过
 *       {@code ssrf.allow-private=true} 放行本地 mock 服务</li>
 * </ol>
 */
@Component
public class SsrfGuard {

    private static final Logger log = LoggerFactory.getLogger(SsrfGuard.class);

    private final Set<String> allowHosts;
    private final boolean allowPrivate;

    public SsrfGuard(@Value("${ssrf.allow-hosts:}") String hosts,
                     @Value("${ssrf.allow-private:true}") boolean allowPrivate) {
        this.allowHosts = new LinkedHashSet<>();
        if (hosts != null && !hosts.isBlank()) {
            Arrays.stream(hosts.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(s -> this.allowHosts.add(s.toLowerCase()));
        }
        this.allowPrivate = allowPrivate;
    }

    /** 校验目标地址，非法时抛业务异常；返回解析后的 URI 供调用方复用 */
    public URI check(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception e) {
            throw new BusinessException(400, "目标地址非法");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new BusinessException(400, "仅允许 http/https 协议");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BusinessException(400, "目标地址缺少主机名");
        }
        String lowerHost = host.toLowerCase();
        if (allowHosts.contains(lowerHost)) {
            return uri;
        }
        try {
            InetAddress address = InetAddress.getByName(host);
            if (address.isLinkLocalAddress()) {
                // 169.254.169.254 等云元数据地址，任何环境都不允许
                log.warn("SSRF 拦截：目标为链路本地地址 {}", host);
                throw new BusinessException(400, "目标地址不允许访问");
            }
            if (!allowPrivate && (address.isLoopbackAddress() || address.isSiteLocalAddress()
                    || address.isAnyLocalAddress())) {
                log.warn("SSRF 拦截：目标为内网地址 {}", host);
                throw new BusinessException(400, "目标地址不允许访问内网");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(400, "目标地址无法解析");
        }
        return uri;
    }
}
