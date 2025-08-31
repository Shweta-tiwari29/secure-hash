import java.util.*;

class SecureHashDatabase {
    // Simple Account Record
    static class Account {
        String id, name;
        int balance;
        Account(String id, String name, int balance) {
            this.id = id; this.name = name; this.balance = balance;
        }
        public String toString() {
            return id + " | " + name + " | " + balance;
        }
    }

    // Custom hash function (FNV-1a like)
    static int customHash(String key, int size) {
        int hash = 0x811c9dc5;
        for (char c : key.toCharArray()) {
            hash ^= c;
            hash *= 0x01000193;
        }
        return (hash & 0x7fffffff) % size;
    }

    // ============= Collision Handling =============

    // 1. Chaining
    static class ChainingHashTable {
        List<Account>[] table;
        ChainingHashTable(int size) {
            table = new ArrayList[size];
            for (int i = 0; i < size; i++) table[i] = new ArrayList<>();
        }
        void put(Account acc) {
            int idx = customHash(acc.id, table.length);
            table[idx].add(acc);
        }
        Account get(String id) {
            int idx = customHash(id, table.length);
            for (Account a : table[idx]) if (a.id.equals(id)) return a;
            return null;
        }
    }

    // 2. Linear Probing
    static class LinearProbingHashTable {
        Account[] table;
        LinearProbingHashTable(int size) { table = new Account[size]; }
        void put(Account acc) {
            int idx = customHash(acc.id, table.length);
            while (table[idx] != null) idx = (idx + 1) % table.length;
            table[idx] = acc;
        }
        Account get(String id) {
            int idx = customHash(id, table.length);
            while (table[idx] != null) {
                if (table[idx].id.equals(id)) return table[idx];
                idx = (idx + 1) % table.length;
            }
            return null;
        }
    }

    // 3. Quadratic Probing
    static class QuadraticProbingHashTable {
        Account[] table;
        QuadraticProbingHashTable(int size) { table = new Account[size]; }
        void put(Account acc) {
            int idx = customHash(acc.id, table.length), i = 0;
            while (table[idx] != null) {
                idx = (idx + i * i) % table.length;
                i++;
            }
            table[idx] = acc;
        }
        Account get(String id) {
            int idx = customHash(id, table.length), i = 0;
            while (table[idx] != null) {
                if (table[idx].id.equals(id)) return table[idx];
                idx = (idx + i * i) % table.length;
                i++;
            }
            return null;
        }
    }

    // 4. Cubic Probing
    static class CubicProbingHashTable {
        Account[] table;
        CubicProbingHashTable(int size) { table = new Account[size]; }
        void put(Account acc) {
            int idx = customHash(acc.id, table.length), i = 0;
            while (table[idx] != null) {
                idx = (idx + i * i * i) % table.length;
                i++;
            }
            table[idx] = acc;
        }
        Account get(String id) {
            int idx = customHash(id, table.length), i = 0;
            while (table[idx] != null) {
                if (table[idx].id.equals(id)) return table[idx];
                idx = (idx + i * i * i) % table.length;
                i++;
            }
            return null;
        }
    }

    // ================= Test =================
    public static void main(String[] args) {
        int SIZE = 10;
        
        // Test Chaining
        ChainingHashTable chain = new ChainingHashTable(SIZE);
        chain.put(new Account("101","Alice",5000));
        chain.put(new Account("111","Bob",7000));
        System.out.println("Chaining -> " + chain.get("101"));

        // Test Linear Probing
        LinearProbingHashTable linear = new LinearProbingHashTable(SIZE);
        linear.put(new Account("201","Charlie",8000));
        linear.put(new Account("211","David",6000));
        System.out.println("Linear -> " + linear.get("211"));

        // Test Quadratic Probing
        QuadraticProbingHashTable quadratic = new QuadraticProbingHashTable(SIZE);
        quadratic.put(new Account("301","Eve",9000));
        quadratic.put(new Account("311","Frank",4000));
        System.out.println("Quadratic -> " + quadratic.get("301"));

        // Test Cubic Probing
        CubicProbingHashTable cubic = new CubicProbingHashTable(SIZE);
        cubic.put(new Account("401","Grace",10000));
        cubic.put(new Account("411","Heidi",2000));
        System.out.println("Cubic -> " + cubic.get("411"));
    }
}
