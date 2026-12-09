package com.onatarslan.deeptodo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

// Uygulamanın giriş noktası. @SpringBootApplication = @SpringBootConfiguration + @EnableAutoConfiguration
// + @ComponentScan: bu paket ve alt paketleri taranır, classpath'teki modüllerin auto-configuration'ları değerlendirilir.
@SpringBootApplication
public class DeeptodoApplication {

	public static void main(String[] args) {
		SpringApplication.run(DeeptodoApplication.class, args);
	}

}
