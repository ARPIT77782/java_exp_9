import java.lang.annotation.*;
import java.lang.reflect.*;
import java.util.*;

/**
 * Part C: Simulated Spring @Transactional + Hibernate persistence.
 * In-memory accounts + transaction log. Transaction manager supports
 * begin/commit/rollback and a tiny proxy that honors @Transactional.
 */
public class PartC_Transactions {

    /* ======== Annotation ======== */
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
    public @interface Transactional {}

    /* ======== Entities ======== */
    static class Account {
        private long id;
        private String holder;
        private double balance;

        public Account(long id, String holder, double balance) {
            this.id = id; this.holder = holder; this.balance = balance;
        }
        public long getId() { return id; }
        public String getHolder() { return holder; }
        public double getBalance() { return balance; }
        public void setBalance(double b) { balance = b; }
        @Override public String toString() {
            return "Account{id=" + id + ", holder='" + holder + "', balance=" + balance + "}";
        }
    }

    static class Txn {
        private final UUID id = UUID.randomUUID();
        private final long fromId;
        private final long toId;
        private final double amount;
        private final Date created = new Date();

        public Txn(long fromId, long toId, double amount) {
            this.fromId = fromId; this.toId = toId; this.amount = amount;
        }
        @Override public String toString() {
            return "Txn{id=" + id + ", from=" + fromId + ", to=" + toId + ", amount=" + amount + ", at=" + created + "}";
        }
    }

    /* ======== In-memory DAOs ======== */
    interface AccountDao {
        Account findById(long id);
        void save(Account a);
        void update(Account a);
        Collection<Account> findAll();
    }

    interface TxnDao {
        void save(Txn t);
        List<Txn> findAll();
    }

    /* ======== Transaction Manager with snapshot store ======== */
    static class TransactionManager {
        private final Map<Long, Account> baseAccounts = new LinkedHashMap<>();
        private final List<Txn> baseTxns = new ArrayList<>();
        private final ThreadLocal<Map<Long, Account>> txAccounts = new ThreadLocal<>();
        private final ThreadLocal<List<Txn>> txTxnLog = new ThreadLocal<>();

        public <T> T runInTransaction(CallableWithException<T> body) {
            if (txAccounts.get() != null) {
                // Nested transaction — just run
                try { return body.call(); } catch (RuntimeException e) { throw e; } catch (Exception e) { throw new RuntimeException(e); }
            }
            // Begin
            txAccounts.set(deepCopy(baseAccounts));
            txTxnLog.set(new ArrayList<>());
            try {
                T result = body.call();
                // Commit
                baseAccounts.clear();
                baseAccounts.putAll(txAccounts.get());
                baseTxns.addAll(txTxnLog.get());
                return result;
            } catch (Exception e) {
                // Rollback: discard thread-local snapshots
                return rethrow(e);
            } finally {
                txAccounts.remove();
                txTxnLog.remove();
            }
        }

        @SuppressWarnings("unchecked")
        private <T> T rethrow(Exception e) {
            if (e instanceof RuntimeException) throw (RuntimeException) e;
            throw new RuntimeException(e);
        }

        private Map<Long, Account> deepCopy(Map<Long, Account> src) {
            Map<Long, Account> copy = new LinkedHashMap<>();
            for (Map.Entry<Long, Account> e : src.entrySet()) {
                Account a = e.getValue();
                copy.put(e.getKey(), new Account(a.getId(), a.getHolder(), a.getBalance()));
            }
            return copy;
        }

        // Accessors used by DAOs depending on tx state
        Map<Long, Account> currentAccounts() { return txAccounts.get() != null ? txAccounts.get() : baseAccounts; }
        List<Txn> currentTxns() { return txAccounts.get() != null ? txTxnLog.get() : baseTxns; }
    }

    /* ======== DAO impls using TransactionManager's current store ======== */
    static class AccountDaoImpl implements AccountDao {
        private final TransactionManager tm;
        AccountDaoImpl(TransactionManager tm) { this.tm = tm; }
        public Account findById(long id) { return tm.currentAccounts().get(id); }
        public void save(Account a) { tm.currentAccounts().put(a.getId(), a); }
        public void update(Account a) { tm.currentAccounts().put(a.getId(), a); }
        public Collection<Account> findAll() { return tm.currentAccounts().values(); }
    }

    static class TxnDaoImpl implements TxnDao {
        private final TransactionManager tm;
        TxnDaoImpl(TransactionManager tm) { this.tm = tm; }
        public void save(Txn t) { tm.currentTxns().add(t); }
        public List<Txn> findAll() { return tm.currentTxns(); }
    }

    /* ======== Service ======== */
    interface AccountService {
        @Transactional
        void transfer(long fromId, long toId, double amount);
        void printAccounts();
        void printTxns();
    }

    static class AccountServiceImpl implements AccountService {
        private final AccountDao accountDao;
        private final TxnDao txnDao;

        AccountServiceImpl(AccountDao accountDao, TxnDao txnDao) {
            this.accountDao = accountDao; this.txnDao = txnDao;
        }

        @Override @Transactional
        public void transfer(long fromId, long toId, double amount) {
            if (amount <= 0) throw new IllegalArgumentException("Amount must be positive");

            Account from = accountDao.findById(fromId);
            Account to = accountDao.findById(toId);
            if (from == null || to == null) throw new NoSuchElementException("Account not found");

            if (from.getBalance() < amount) throw new IllegalStateException("Insufficient funds");

            from.setBalance(from.getBalance() - amount);
            to.setBalance(to.getBalance() + amount);
            accountDao.update(from);
            accountDao.update(to);

            // Log transaction
            txnDao.save(new Txn(fromId, toId, amount));
        }

        @Override public void printAccounts() {
            accountDao.findAll().forEach(System.out::println);
        }

        @Override public void printTxns() {
            if (txnDao.findAll().isEmpty()) System.out.println("(no transactions yet)");
            else txnDao.findAll().forEach(System.out::println);
        }
    }

    /* ======== Tiny transactional proxy (AOP-ish) ======== */
    static class TxProxy {
        static <T> T wrapTransactional(Class<T> iface, T target, TransactionManager tm) {
            return iface.cast(Proxy.newProxyInstance(
                    iface.getClassLoader(),
                    new Class<?>[]{iface},
                    (proxy, method, args) -> {
                        Method implMethod = target.getClass().getMethod(method.getName(), method.getParameterTypes());
                        boolean tx = implMethod.isAnnotationPresent(Transactional.class) ||
                                     method.isAnnotationPresent(Transactional.class);
                        if (!tx) return method.invoke(target, args);
                        return tm.runInTransaction(() -> {
                            try { return method.invoke(target, args); }
                            catch (InvocationTargetException ite) { throw ite.getTargetException(); }
                        });
                    }
            ));
        }
    }

    /* ======== Demo ======== */
    public static void main(String[] args) {
        TransactionManager tm = new TransactionManager();
        AccountDao accDao = new AccountDaoImpl(tm);
        TxnDao txnDao = new TxnDaoImpl(tm);

        // Seed accounts (outside tx is fine)
        accDao.save(new Account(101, "Alice", 1000.0));
        accDao.save(new Account(102, "Bob",   500.0));

        AccountServiceImpl impl = new AccountServiceImpl(accDao, txnDao);
        AccountService service = TxProxy.wrapTransactional(AccountService.class, impl, tm);

        System.out.println("== Initial Accounts ==");
        service.printAccounts();

        System.out.println("\n== Successful transfer: 200 from 101 -> 102 ==");
        service.transfer(101, 102, 200.0);
        service.printAccounts();
        System.out.println("Transactions:");
        service.printTxns();

        System.out.println("\n== Failing transfer (rollback): 2000 from 102 -> 101 ==");
        try {
            service.transfer(102, 101, 2000.0); // Bob doesn't have enough
        } catch (Exception e) {
            System.out.println("Transfer failed: " + e.getMessage());
        }
        System.out.println("After failed transfer (state should be unchanged):");
        service.printAccounts();
        System.out.println("Transactions (unchanged for failed tx):");
        service.printTxns();
    }

    /* ======== Functional helper ======== */
    @FunctionalInterface
    interface CallableWithException<T> { T call() throws Exception; }
}