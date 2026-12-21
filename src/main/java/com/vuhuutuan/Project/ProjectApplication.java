package com.vuhuutuan.Project;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ProjectApplication {

	public static void main(String[] args) {
		if (!com.vuhuutuan.Project.config.DesktopLauncher.isDesktop()) {
			SpringApplication.run(ProjectApplication.class, args);
			return;
		}
		// Bản cài đặt .exe: hỏi cấu hình CSDL, mở cửa sổ phần mềm, tránh chạy hai lần.
		try {
			if (!com.vuhuutuan.Project.config.DesktopLauncher.prepare()) {
				System.exit(0);
			}
			SpringApplication application = new SpringApplication(ProjectApplication.class);
			application.setHeadless(false); // cần cho hộp thoại và biểu tượng ở khay hệ thống
			application.run(args);
		} catch (Throwable error) {
			com.vuhuutuan.Project.config.DesktopLauncher.startupFailed(error);
		}
	}

}
    