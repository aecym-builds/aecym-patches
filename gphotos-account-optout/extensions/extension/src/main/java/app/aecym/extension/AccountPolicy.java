package app.aecym.extension;

import android.accounts.Account;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Runtime half of the "Account opt-out" patch.
 *
 * Injected code replaces the array returned by
 * {@code AccountManager.getAccountsByType("com.google")} with
 * {@link #filterAccounts(Account[], String)}.
 *
 * The list of accounts to drop comes from two sources, merged:
 * <ol>
 *   <li>the string baked in at patch time (the patch option), and</li>
 *   <li>an optional file, {@code removed_accounts.txt}, in Photos' external
 *       files directory, one email per line, re-read when its timestamp
 *       changes. It is only a convenience for devices where that directory is
 *       writable; a missing file is not an error.</li>
 * </ol>
 */
public final class AccountPolicy {

    private static final String REMOVED_FILE = "removed_accounts.txt";

    private AccountPolicy() {
    }

    /**
     * @param accounts accounts returned by AccountManager, may be {@code null}.
     * @param baked    comma/newline separated emails from the patch option, may be empty.
     * @return only the accounts that are not in the removal list. Never {@code null}
     *         unless the input was {@code null}.
     */
    public static Account[] filterAccounts(Account[] accounts, String baked) {
        if (accounts == null || accounts.length == 0) {
            return accounts;
        }

        Set<String> removed = parse(baked);
        removed.addAll(fromFile());
        if (removed.isEmpty()) {
            return accounts;
        }

        List<Account> kept = new ArrayList<>(accounts.length);
        for (Account account : accounts) {
            if (account == null) {
                continue;
            }
            String name = account.name;
            if (name != null && removed.contains(name.trim().toLowerCase(Locale.ROOT))) {
                continue;
            }
            kept.add(account);
        }

        return kept.toArray(new Account[0]);
    }

    private static Set<String> parse(String value) {
        Set<String> emails = new HashSet<>();
        if (value == null || value.isEmpty()) {
            return emails;
        }
        for (String part : value.split("[,;\\s]+")) {
            String email = part.trim();
            if (!email.isEmpty()) {
                emails.add(email.toLowerCase(Locale.ROOT));
            }
        }
        return emails;
    }

    private static volatile Set<String> fileEmails;
    private static volatile long fileModified = -1L;

    private static Set<String> fromFile() {
        File file = removedFile();
        if (file == null || !file.isFile()) {
            fileEmails = null;
            fileModified = -1L;
            return java.util.Collections.emptySet();
        }

        long modified = file.lastModified();
        Set<String> cached = fileEmails;
        if (cached != null && modified == fileModified) {
            return cached;
        }

        Set<String> emails = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String email = line.trim();
                if (email.isEmpty() || email.startsWith("#")) {
                    continue;
                }
                emails.add(email.toLowerCase(Locale.ROOT));
            }
        } catch (Throwable ignored) {
            return java.util.Collections.emptySet();
        }

        fileEmails = emails;
        fileModified = modified;
        return emails;
    }

    private static File removedFile() {
        try {
            // Only used as an optional override; if the path is not readable on
            // this Android version the baked list is still applied.
            return new File(
                "/sdcard/Android/data/com.google.android.apps.photos/files/" + REMOVED_FILE);
        } catch (Throwable t) {
            return null;
        }
    }
}
