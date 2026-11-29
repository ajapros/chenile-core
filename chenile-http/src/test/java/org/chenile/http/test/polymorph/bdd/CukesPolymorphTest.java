package org.chenile.http.test.polymorph.bdd;

import io.cucumber.junit.Cucumber;
import io.cucumber.junit.CucumberOptions;
import org.junit.runner.RunWith;

@RunWith(Cucumber.class)
@CucumberOptions(
        features = "src/test/resources/features",
        glue = {"classpath:org/chenile/http/test/polymorph/bdd", "classpath:org/chenile/cucumber/rest"},
        plugin = "pretty")
public class CukesPolymorphTest {
}
