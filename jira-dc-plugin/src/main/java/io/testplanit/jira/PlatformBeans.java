package io.testplanit.jira;

import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.AbstractBeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Registers the REST resources and the admin servlet as Spring beans, in the
 * variant that fits the running Jira. Jira 11 exports only {@code jakarta.*}
 * and Jira 10 only {@code javax.*}, so each of these classes exists twice in
 * the JAR: the {@code jakarta} source, and a {@code javax} copy that the build
 * generates into {@link #JAVAX_PACKAGE}.
 *
 * They carry no {@code @Named}/{@code @Component}: the Spring Scanner index
 * would list both variants, and loading the wrong one fails the whole context.
 * atlassian-plugin.xml selects the matching modules by Jira version.
 */
@Component
public class PlatformBeans implements BeanDefinitionRegistryPostProcessor {

    static final String JAKARTA_PACKAGE = "io.testplanit.jira.";
    static final String JAVAX_PACKAGE = "io.testplanit.jira.platform7.";
    static final List<String> CLASSES = List.of(
            "rest.PanelResource", "rest.SettingsResource", "web.AdminServlet");

    private final ClassLoader classLoader;

    public PlatformBeans() {
        this(PlatformBeans.class.getClassLoader());
    }

    PlatformBeans(ClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
        String prefix = hasJakarta() ? JAKARTA_PACKAGE : JAVAX_PACKAGE;
        for (String name : CLASSES) {
            registry.registerBeanDefinition(prefix + name,
                    BeanDefinitionBuilder.genericBeanDefinition(prefix + name)
                            .setAutowireMode(AbstractBeanDefinition.AUTOWIRE_CONSTRUCTOR)
                            .getBeanDefinition());
        }
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        // Only bean definitions are contributed.
    }

    private boolean hasJakarta() {
        try {
            Class.forName("jakarta.ws.rs.Path", false, classLoader);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
