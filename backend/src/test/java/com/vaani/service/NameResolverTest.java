package com.vaani.service;

import com.vaani.entity.Business;
import com.vaani.entity.Customer;
import com.vaani.entity.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NameResolverTest {

    private NameResolver nameResolver;
    private Business biz;
    private Customer rahul;
    private Customer rahulSharma;
    private Customer rahulVerma;
    private Product riceBag;

    @BeforeEach
    void setUp() {
        nameResolver = new NameResolver();
        biz = new Business("biz-1", "Demo Kirana Store");

        rahul = new Customer();
        rahul.setId("cust-rahul");
        rahul.setName("Rahul");
        rahul.setBusiness(biz);

        rahulSharma = new Customer();
        rahulSharma.setId("cust-rahul-sharma");
        rahulSharma.setName("Rahul Sharma");
        rahulSharma.setBusiness(biz);

        rahulVerma = new Customer();
        rahulVerma.setId("cust-rahul-verma");
        rahulVerma.setName("Rahul Verma");
        rahulVerma.setBusiness(biz);

        riceBag = new Product();
        riceBag.setId("prod-rice");
        riceBag.setName("Rice bag (25kg)");
        riceBag.setUnit("bag");
        riceBag.setPrice(500);
        riceBag.setCurrentStock(40);
        riceBag.setLowStockThreshold(10);
        riceBag.setAliases("rice,chawal,basmati,chaawal");
        riceBag.setBusiness(biz);
    }

    @Test
    @DisplayName("Exact match: 'rahul'")
    void testResolveCustomer_rahul() {
        var result = nameResolver.resolveCustomer("rahul", List.of(rahul));
        assertTrue(result.isSingle());
        assertEquals("cust-rahul", result.getMatch().getId());
    }

    @Test
    @DisplayName("Normalisation: 'Rahul ' with trailing whitespace and case difference")
    void testResolveCustomer_RahulWithTrailingSpace() {
        var result = nameResolver.resolveCustomer("Rahul ", List.of(rahul));
        assertTrue(result.isSingle());
        assertEquals("cust-rahul", result.getMatch().getId());
    }

    @Test
    @DisplayName("Alias match: 'chawal' resolves to Rice bag (25kg)")
    void testResolveProduct_chawal() {
        var result = nameResolver.resolveProduct("chawal", List.of(riceBag));
        assertTrue(result.isSingle());
        assertEquals("prod-rice", result.getMatch().getId());
    }

    @Test
    @DisplayName("Base name match: 'rice bag' resolves to Rice bag (25kg)")
    void testResolveProduct_riceBag() {
        var result = nameResolver.resolveProduct("rice bag", List.of(riceBag));
        assertTrue(result.isSingle());
        assertEquals("prod-rice", result.getMatch().getId());
    }

    @Test
    @DisplayName("Full name exact match: 'Rice bag (25kg)'")
    void testResolveProduct_RiceBag25kg() {
        var result = nameResolver.resolveProduct("Rice bag (25kg)", List.of(riceBag));
        assertTrue(result.isSingle());
        assertEquals("prod-rice", result.getMatch().getId());
    }

    @Test
    @DisplayName("Fuzzy match: 'rise bag' resolves to Rice bag (25kg) via Levenshtein distance 1")
    void testResolveProduct_riseBag() {
        var result = nameResolver.resolveProduct("rise bag", List.of(riceBag));
        assertTrue(result.isSingle());
        assertEquals("prod-rice", result.getMatch().getId());
    }

    @Test
    @DisplayName("No match: 'cheeni' returns None when product is absent from catalog")
    void testResolveProduct_cheeniNoMatch() {
        var result = nameResolver.resolveProduct("cheeni", List.of(riceBag));
        assertTrue(result.isNone());
        assertFalse(result.isSingle());
        assertFalse(result.isMultiple());
        assertNull(result.getMatch());
        assertTrue(result.getMatches().isEmpty());
    }

    @Test
    @DisplayName("Multiple matches: two customers with the same first name 'Rahul'")
    void testResolveCustomer_twoCustomersSameFirstName() {
        var result = nameResolver.resolveCustomer("Rahul", List.of(rahulSharma, rahulVerma));
        assertTrue(result.isMultiple());
        assertEquals(2, result.getMatches().size());
        assertTrue(result.getMatches().contains(rahulSharma));
        assertTrue(result.getMatches().contains(rahulVerma));
    }

    @Test
    @DisplayName("Null or blank queries return None")
    void testResolve_nullOrBlankQuery() {
        assertTrue(nameResolver.resolveCustomer(null, List.of(rahul)).isNone());
        assertTrue(nameResolver.resolveCustomer("   ", List.of(rahul)).isNone());
        assertTrue(nameResolver.resolveProduct(null, List.of(riceBag)).isNone());
        assertTrue(nameResolver.resolveProduct("", List.of(riceBag)).isNone());
    }

    @Test
    @DisplayName("Empty candidate list returns None")
    void testResolve_emptyCandidates() {
        assertTrue(nameResolver.resolveCustomer("Rahul", List.of()).isNone());
        assertTrue(nameResolver.resolveProduct("rice", List.of()).isNone());
    }
}
