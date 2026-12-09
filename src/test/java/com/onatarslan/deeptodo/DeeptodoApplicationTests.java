package com.onatarslan.deeptodo;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// Bütün ApplicationContext'in profilsiz (production ayarlarıyla) ayağa kalktığını doğrular.
// Bir bean oluşturulamaz ya da config bağlanamazsa test burada kırılır.
@SpringBootTest
class DeeptodoApplicationTests {

	@Test
	void contextLoads() {
	}

}
