package py.bancoprueba.banca;

import org.springframework.boot.SpringApplication;

public class TestBancaApplication {

	public static void main(String[] args) {
		SpringApplication.from(BancaApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
