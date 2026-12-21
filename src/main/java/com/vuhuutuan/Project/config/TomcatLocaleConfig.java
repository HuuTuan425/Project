package com.vuhuutuan.Project.config;

import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.stereotype.Component;

/**
 * Tomcat mặc định chỉ chấp nhận tối đa 10 ngôn ngữ trong header Accept-Language;
 * trình duyệt cài nhiều ngôn ngữ (ví dụ Edge có 12) sẽ bị lỗi 500 ở mọi trang.
 */
@Component
public class TomcatLocaleConfig implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {

	@Override
	public void customize(TomcatServletWebServerFactory factory) {
		factory.addConnectorCustomizers(connector -> connector.setMaxLocaleCount(100));
	}
}
