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
		if (!com.vuhuutuan.Project.config.DesktopLauncher.prepare(args)) {
			System.exit(0);
		}
		while (true) {
			try {
				SpringApplication application = new SpringApplication(ProjectApplication.class);
				application.setHeadless(false); // cần cho hộp thoại và biểu tượng ở khay hệ thống
				application.run(args);
				return;
			} catch (Throwable error) {
				// Mất mạng giữa chừng thì chờ có mạng rồi thử lại; lỗi khác thì báo rồi tắt.
				if (!com.vuhuutuan.Project.config.DesktopLauncher.startupFailed(error)) {
					return;
				}
			}
		}
	}

}
    