import java.lang.annotation.*;
import java.lang.reflect.*;
import java.util.*;

/**
 * Part A: Simulated Spring-style DI using Java-based @Configuration + @Bean
 * Single-file, no external libraries.
 */
public class PartA_DI {

    /* ======== Mini Annotations (Spring-like) ======== */
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE)
    public @interface Configuration {}

    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
    public @interface Bean {}

    /* ======== Domain classes ======== */
    static class Course {
        private final String title;
        public Course(String title) { this.title = title; }
        public String getTitle() { return title; }
        @Override public String toString() { return "Course{title='" + title + "'}"; }
    }

    static class Student {
        private final String name;
        private final Course course;
        public Student(String name, Course course) {
            this.name = name;
            this.course = course;
        }
        public String getName() { return name; }
        public Course getCourse() { return course; }
        public void printDetails() {
            System.out.println("Student: " + name + " | Enrolled in: " + course.getTitle());
        }
    }

    /* ======== Java-based config ======== */
    @Configuration
    static class AppConfig {
        @Bean
        public Course course() {
            return new Course("Data Structures & Algorithms");
        }
        @Bean
        public Student student(Course course) { // DI by method parameter type
            return new Student("Nikhil Kumar", course);
        }
    }

    /* ======== Tiny DI container ======== */
    static class MiniApplicationContext {
        private final Map<Class<?>, Object> beansByType = new HashMap<>();

        public MiniApplicationContext(Class<?> configClass) {
            if (!configClass.isAnnotationPresent(Configuration.class))
                throw new IllegalArgumentException("@Configuration missing on " + configClass.getName());

            Object configInstance = instantiate(configClass);
            // Create @Bean methods in dependency order (resolve parameters first)
            for (Method m : configClass.getDeclaredMethods()) {
                if (!m.isAnnotationPresent(Bean.class)) continue;
                Object[] args = Arrays.stream(m.getParameterTypes())
                        .map(this::getOrCreateBeanByType)
                        .toArray();
                Object bean = invoke(configInstance, m, args);
                beansByType.put(m.getReturnType(), bean);
            }
        }

        private Object getOrCreateBeanByType(Class<?> type) {
            if (beansByType.containsKey(type)) return beansByType.get(type);
            // If no bean yet, try to create via no-arg ctor (fallback)
            Object instance = instantiate(type);
            beansByType.put(type, instance);
            return instance;
        }

        private Object instantiate(Class<?> c) {
            try {
                Constructor<?> ctor = c.getDeclaredConstructor();
                ctor.setAccessible(true);
                return ctor.newInstance();
            } catch (Exception e) {
                throw new RuntimeException("Failed to instantiate " + c.getName(), e);
            }
        }

        private Object invoke(Object target, Method m, Object[] args) {
            try {
                m.setAccessible(true);
                return m.invoke(target, args);
            } catch (Exception e) {
                throw new RuntimeException("Failed to invoke @Bean method " + m.getName(), e);
            }
        }

        public <T> T getBean(Class<T> type) {
            return type.cast(beansByType.get(type));
        }
    }

    /* ======== Demo ======== */
    public static void main(String[] args) {
        MiniApplicationContext ctx = new MiniApplicationContext(AppConfig.class);
        Student s = ctx.getBean(Student.class);
        s.printDetails(); // demonstrates successful DI via Java-based config
    }
}

