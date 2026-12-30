package io.testplanit.jira;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.SimpleBeanDefinitionRegistry;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class PlatformBeansTest {

    @Test
    void registersTheJakartaClassesWhenJakartaIsAvailable() {
        assertThat(registeredClasses(getClass().getClassLoader())).containsExactlyInAnyOrder(
                "io.testplanit.jira.rest.PanelResource",
                "io.testplanit.jira.rest.SettingsResource",
                "io.testplanit.jira.web.AdminServlet");
    }

    @Test
    void registersTheJavaxCopyWhenJakartaIsMissing() {
        ClassLoader jira10 = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("jakarta.")) {
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }
        };

        List<String> classes = registeredClasses(jira10);

        assertThat(classes).containsExactlyInAnyOrder(
                "io.testplanit.jira.platform7.rest.PanelResource",
                "io.testplanit.jira.platform7.rest.SettingsResource",
                "io.testplanit.jira.platform7.web.AdminServlet");
        // The names are strings, so a class missing from the generated copy would only fail in Jira.
        assertThat(classes).allSatisfy(name -> assertThatCode(() -> Class.forName(name)).doesNotThrowAnyException());
    }

    private static List<String> registeredClasses(ClassLoader classLoader) {
        SimpleBeanDefinitionRegistry registry = new SimpleBeanDefinitionRegistry();
        new PlatformBeans(classLoader).postProcessBeanDefinitionRegistry(registry);
        return Arrays.stream(registry.getBeanDefinitionNames())
                .map(registry::getBeanDefinition)
                .map(BeanDefinition::getBeanClassName)
                .toList();
    }
}
