package com.vuhuutuan.Project.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.RequestDataValueProcessor;

import java.util.Map;

/**
 * Thymeleaf calls this bean for every form rendered with {@code th:action} and adds the
 * returned fields as hidden inputs, so forms carry the CSRF token automatically.
 */
@Component("requestDataValueProcessor")
public class CsrfRequestDataValueProcessor implements RequestDataValueProcessor {
    private final CsrfTokenService csrfTokenService;

    public CsrfRequestDataValueProcessor(CsrfTokenService csrfTokenService) {
        this.csrfTokenService = csrfTokenService;
    }

    private static final String FORM_METHOD_ATTRIBUTE =
            CsrfRequestDataValueProcessor.class.getName() + ".FORM_METHOD";

    @Override
    public String processAction(HttpServletRequest request, String action, String httpMethod) {
        // Thymeleaf calls this right before getExtraHiddenFields for the same form.
        request.setAttribute(FORM_METHOD_ATTRIBUTE, httpMethod);
        return action;
    }

    @Override
    public String processFormFieldValue(HttpServletRequest request, String name, String value, String type) {
        return value;
    }

    @Override
    public Map<String, String> getExtraHiddenFields(HttpServletRequest request) {
        Object method = request.getAttribute(FORM_METHOD_ATTRIBUTE);
        request.removeAttribute(FORM_METHOD_ATTRIBUTE);
        if (method == null || "GET".equalsIgnoreCase(method.toString())) {
            // Never put the token in a GET form: it would end up in the URL.
            return Map.of();
        }
        return Map.of(CsrfTokenService.PARAMETER_NAME, csrfTokenService.getOrCreateToken(request));
    }

    @Override
    public String processUrl(HttpServletRequest request, String url) {
        return url;
    }
}
