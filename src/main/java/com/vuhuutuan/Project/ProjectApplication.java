package com.vuhuutuan.Project;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ProjectApplication {

	public static void main(String[] args) {
		// Bản cài đặt .exe: kiểm tra cấu hình CSDL và tránh chạy hai lần trước khi khởi động.
		if (!com.vuhuutuan.Project.config.DesktopLauncher.prepare()) {
			return;
		}
		SpringApplication.run(ProjectApplication.class, args);
	}

}
    