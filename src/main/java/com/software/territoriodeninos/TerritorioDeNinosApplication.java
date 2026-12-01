package com.software.territoriodeninos;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication
@EnableScheduling
@EnableAsync
public class TerritorioDeNinosApplication {

	@Value("${app.timezone:America/Bogota}")
	private String appTimezone;

	@PostConstruct
	void initTimezone() {
		TimeZone.setDefault(TimeZone.getTimeZone(appTimezone));
	}

	public static void main(String[] args) {
		String tz = System.getProperty("app.timezone",
				System.getenv().getOrDefault("APP_TIMEZONE",
						System.getenv().getOrDefault("TZ", "America/Bogota")));
		TimeZone.setDefault(TimeZone.getTimeZone(tz));
		SpringApplication.run(TerritorioDeNinosApplication.class, args);
	}

}
