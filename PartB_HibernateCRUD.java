import java.lang.annotation.*;
import java.util.*;

/**
 * Part B: Simulated Hibernate/JPA CRUD with @Entity/@Id/@Column using
 * an in-memory Session/SessionFactory. No DB required.
 */
public class PartB_HibernateCRUD {

    /* ======== Minimal JPA-like annotations ======== */
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE)
    public @interface Entity { String name() default ""; }

    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.FIELD)
    public @interface Id {}

    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.FIELD)
    public @interface Column { String name() default ""; }

    /* ======== Entity ======== */
    @Entity(name = "students")
    public static class Student {
        @Id
        private Long id;

        @Column(name = "name")
        private String name;

        @Column(name = "email")
        private String email;

        public Student() {}
        public Student(Long id, String name, String email) {
            this.id = id; this.name = name; this.email = email;
        }
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }

        @Override public String toString() {
            return "Student{id=" + id + ", name='" + name + "', email='" + email + "'}";
        }
    }

    /* ======== Fake Hibernate Session/Factory ======== */
    static class SessionFactory {
        final Map<Long, Student> store = new LinkedHashMap<>();
        public Session openSession() { return new Session(store); }
        public void close() {}
    }

    static class Session implements AutoCloseable {
        private final Map<Long, Student> store;
        private boolean txActive = false;

        Session(Map<Long, Student> store) { this.store = store; }

        public void beginTransaction() { txActive = true; }
        public void commit() { txActive = false; }
        public void rollback() { txActive = false; }

        // CRUD
        public void save(Student s) {
            if (s.getId() == null) throw new IllegalArgumentException("id cannot be null");
            store.put(s.getId(), copy(s));
        }
        public Student get(Class<Student> cls, Long id) {
            Student s = store.get(id);
            return s == null ? null : copy(s);
        }
        public void update(Student s) {
            if (!store.containsKey(s.getId())) throw new NoSuchElementException("Not found: " + s.getId());
            store.put(s.getId(), copy(s));
        }
        public void delete(Student s) {
            store.remove(s.getId());
        }
        public List<Student> createQueryAll() {
            List<Student> out = new ArrayList<>();
            for (Student s : store.values()) out.add(copy(s));
            return out;
        }

        private Student copy(Student s) {
            return new Student(s.getId(), s.getName(), s.getEmail());
        }

        @Override public void close() { /* noop */ }
    }

    /* ======== Demo ======== */
    public static void main(String[] args) {
        SessionFactory sf = new SessionFactory();

        try (Session session = sf.openSession()) {
            session.beginTransaction();

            // Create
            Student s1 = new Student(1L, "Nikhil Kumar", "nikhil@example.com");
            Student s2 = new Student(2L, "Asha Verma", "asha@example.com");
            session.save(s1);
            session.save(s2);

            // Read all
            System.out.println("All students after INSERT:");
            session.createQueryAll().forEach(System.out::println);

            // Read by id
            System.out.println("Get id=1 -> " + session.get(Student.class, 1L));

            // Update
            Student toUpdate = session.get(Student.class, 2L);
            toUpdate.setEmail("asha.v@school.edu");
            session.update(toUpdate);

            System.out.println("All students after UPDATE:");
            session.createQueryAll().forEach(System.out::println);

            // Delete
            Student toDelete = session.get(Student.class, 1L);
            session.delete(toDelete);

            System.out.println("All students after DELETE id=1:");
            session.createQueryAll().forEach(System.out::println);

            session.commit();
        }

        sf.close();
    }
}

