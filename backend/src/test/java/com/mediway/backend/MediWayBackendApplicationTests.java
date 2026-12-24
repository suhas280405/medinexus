package com.mediway.backend;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.context.SpringBootTest;

/*
 * TESTS SUMMARY (MediWayBackendApplicationTests):
 * - contextLoads(): Sanity check to ensure Spring context starts correctly : Positive
 */
@Tag("mysql")
@ActiveProfiles("test")
@org.springframework.test.context.ContextConfiguration(initializers=DisposableMySqlGuard.class)
@SpringBootTest
class MediWayBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
