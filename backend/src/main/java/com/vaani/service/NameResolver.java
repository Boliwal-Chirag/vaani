package com.vaani.service;

import com.vaani.entity.Customer;
import com.vaani.entity.Product;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

@Service
public class NameResolver {

    /**
     * Tri-state resolution result representing a single match, multiple ambiguous matches, or none.
     */
    public static class ResolutionResult<T> {
        public enum Status {
            SINGLE,
            MULTIPLE,
            NONE
        }

        private final Status status;
        private final List<T> matches;

        private ResolutionResult(Status status, List<T> matches) {
            this.status = status;
            this.matches = matches != null ? List.copyOf(matches) : List.of();
        }

        public static <T> ResolutionResult<T> single(T match) {
            if (match == null) {
                return none();
            }
            return new ResolutionResult<>(Status.SINGLE, List.of(match));
        }

        public static <T> ResolutionResult<T> multiple(List<T> matches) {
            if (matches == null || matches.isEmpty()) {
                return none();
            }
            if (matches.size() == 1) {
                return single(matches.get(0));
            }
            return new ResolutionResult<>(Status.MULTIPLE, matches);
        }

        public static <T> ResolutionResult<T> none() {
            return new ResolutionResult<>(Status.NONE, List.of());
        }

        public Status getStatus() {
            return status;
        }

        public boolean isSingle() {
            return status == Status.SINGLE;
        }

        public boolean isMultiple() {
            return status == Status.MULTIPLE;
        }

        public boolean isNone() {
            return status == Status.NONE;
        }

        public T getMatch() {
            return matches.isEmpty() ? null : matches.get(0);
        }

        public List<T> getMatches() {
            return matches;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ResolutionResult<?> that)) return false;
            return status == that.status && matches.equals(that.matches);
        }

        @Override
        public int hashCode() {
            return Objects.hash(status, matches);
        }

        @Override
        public String toString() {
            return "ResolutionResult{" +
                    "status=" + status +
                    ", matches=" + matches +
                    '}';
        }
    }

    /**
     * Normalise text: lowercase, strip punctuation, trim, and collapse consecutive whitespace.
     */
    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        return input.toLowerCase()
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /**
     * Computes classic Levenshtein distance between two strings.
     */
    public static int levenshteinDistance(String s1, String s2) {
        if (s1 == null || s2 == null) {
            return (s1 == null && s2 == null) ? 0 : (s1 == null ? s2.length() : s1.length());
        }
        if (s1.equals(s2)) {
            return 0;
        }
        int len1 = s1.length();
        int len2 = s2.length();
        if (len1 == 0) return len2;
        if (len2 == 0) return len1;

        int[] prev = new int[len2 + 1];
        int[] curr = new int[len2 + 1];

        for (int j = 0; j <= len2; j++) {
            prev[j] = j;
        }

        for (int i = 1; i <= len1; i++) {
            curr[0] = i;
            char c1 = s1.charAt(i - 1);
            for (int j = 1; j <= len2; j++) {
                char c2 = s2.charAt(j - 1);
                int cost = (c1 == c2) ? 0 : 1;
                curr[j] = Math.min(
                        Math.min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost
                );
            }
            System.arraycopy(curr, 0, prev, 0, len2 + 1);
        }
        return prev[len2];
    }

    /**
     * Sensible threshold for fuzzy matching based on string length.
     */
    public static int maxAllowedDistance(int len1, int len2) {
        int maxLen = Math.max(len1, len2);
        if (maxLen <= 3) {
            return 0; // Short words must be exact
        } else if (maxLen <= 5) {
            return 1;
        } else if (maxLen <= 10) {
            return 2;
        } else {
            return 3;
        }
    }

    /**
     * Resolves a customer by name against candidates.
     */
    public ResolutionResult<Customer> resolveCustomer(String query, List<Customer> candidates) {
        return resolve(
                query,
                candidates,
                customer -> getCustomerExactNames(customer),
                customer -> Collections.emptyList()
        );
    }

    /**
     * Resolves a product by name or alias against candidates.
     */
    public ResolutionResult<Product> resolveProduct(String query, List<Product> candidates) {
        return resolve(
                query,
                candidates,
                product -> getProductExactNames(product),
                product -> getProductAliases(product)
        );
    }

    /**
     * Generic resolution pipeline:
     * 1. Normalise query and candidate forms.
     * 2. Exact match on primary names.
     * 3. Alias match.
     * 4. Fuzzy match using Levenshtein distance with sensible length-based threshold.
     */
    public <T> ResolutionResult<T> resolve(String query,
                                           List<T> candidates,
                                           Function<T, List<String>> exactNamesExtractor,
                                           Function<T, List<String>> aliasesExtractor) {
        if (candidates == null || candidates.isEmpty()) {
            return ResolutionResult.none();
        }

        String normQuery = normalize(query);
        if (normQuery.isEmpty()) {
            return ResolutionResult.none();
        }

        // --- Phase 1: Exact Match ---
        Set<T> exactMatches = new LinkedHashSet<>();
        for (T candidate : candidates) {
            List<String> exactNames = exactNamesExtractor.apply(candidate);
            if (exactNames != null) {
                for (String name : exactNames) {
                    if (normQuery.equals(normalize(name))) {
                        exactMatches.add(candidate);
                        break;
                    }
                }
            }
        }
        if (!exactMatches.isEmpty()) {
            List<T> list = new ArrayList<>(exactMatches);
            return list.size() == 1 ? ResolutionResult.single(list.get(0)) : ResolutionResult.multiple(list);
        }

        // --- Phase 2: Alias Match ---
        Set<T> aliasMatches = new LinkedHashSet<>();
        for (T candidate : candidates) {
            List<String> aliases = aliasesExtractor.apply(candidate);
            if (aliases != null) {
                for (String alias : aliases) {
                    if (normQuery.equals(normalize(alias))) {
                        aliasMatches.add(candidate);
                        break;
                    }
                }
            }
        }
        if (!aliasMatches.isEmpty()) {
            List<T> list = new ArrayList<>(aliasMatches);
            return list.size() == 1 ? ResolutionResult.single(list.get(0)) : ResolutionResult.multiple(list);
        }

        // --- Phase 3: Fuzzy Match ---
        int bestDistance = Integer.MAX_VALUE;
        Set<T> fuzzyMatches = new LinkedHashSet<>();

        for (T candidate : candidates) {
            List<String> allForms = new ArrayList<>();
            List<String> exactNames = exactNamesExtractor.apply(candidate);
            if (exactNames != null) {
                allForms.addAll(exactNames);
            }
            List<String> aliases = aliasesExtractor.apply(candidate);
            if (aliases != null) {
                allForms.addAll(aliases);
            }

            int candidateMinDist = Integer.MAX_VALUE;
            for (String form : allForms) {
                String normForm = normalize(form);
                if (normForm.isEmpty()) {
                    continue;
                }
                int dist = levenshteinDistance(normQuery, normForm);
                int allowedDist = maxAllowedDistance(normQuery.length(), normForm.length());
                if (dist <= allowedDist && dist < candidateMinDist) {
                    candidateMinDist = dist;
                }
            }

            if (candidateMinDist != Integer.MAX_VALUE) {
                if (candidateMinDist < bestDistance) {
                    bestDistance = candidateMinDist;
                    fuzzyMatches.clear();
                    fuzzyMatches.add(candidate);
                } else if (candidateMinDist == bestDistance) {
                    fuzzyMatches.add(candidate);
                }
            }
        }

        if (!fuzzyMatches.isEmpty()) {
            List<T> list = new ArrayList<>(fuzzyMatches);
            return list.size() == 1 ? ResolutionResult.single(list.get(0)) : ResolutionResult.multiple(list);
        }

        return ResolutionResult.none();
    }

    private List<String> getCustomerExactNames(Customer customer) {
        if (customer == null || customer.getName() == null) {
            return Collections.emptyList();
        }
        List<String> names = new ArrayList<>();
        String rawName = customer.getName();
        names.add(rawName);

        // Also add the first token/first name for multi-word names (e.g. "Rahul" for "Rahul Sharma")
        String norm = normalize(rawName);
        String[] tokens = norm.split(" ");
        if (tokens.length > 1 && !tokens[0].isEmpty()) {
            names.add(tokens[0]);
        }
        return names;
    }

    private List<String> getProductExactNames(Product product) {
        if (product == null || product.getName() == null) {
            return Collections.emptyList();
        }
        List<String> names = new ArrayList<>();
        String rawName = product.getName();
        names.add(rawName);

        // Base name without parenthetical details (e.g. "Rice bag" for "Rice bag (25kg)")
        String baseName = rawName.replaceAll("\\s*\\([^)]*\\)", "").trim();
        if (!baseName.isEmpty() && !baseName.equalsIgnoreCase(rawName)) {
            names.add(baseName);
        }
        return names;
    }

    private List<String> getProductAliases(Product product) {
        if (product == null || product.getAliases() == null || product.getAliases().isBlank()) {
            return Collections.emptyList();
        }
        return Arrays.stream(product.getAliases().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
