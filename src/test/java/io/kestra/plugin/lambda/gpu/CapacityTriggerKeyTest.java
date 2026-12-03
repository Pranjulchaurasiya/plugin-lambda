package io.kestra.plugin.lambda.gpu;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CapacityTriggerKeyTest {
    @Test
    void watermarkKeysDoNotCollide() {
        var key1 = CapacityTrigger.watermarkKey("a_b", "c", "gpu_1x_h100_pcie");
        var key2 = CapacityTrigger.watermarkKey("a", "b_c", "gpu_1x_h100_pcie");
        assertThat(key1, not(is(key2)));
        assertTrue(key1.matches("[A-Za-z0-9._-]+"));
    }
}
