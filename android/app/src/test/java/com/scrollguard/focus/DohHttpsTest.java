package com.scrollguard.focus;

import org.junit.Test;
import static org.junit.Assert.*;

public class DohHttpsTest {
    @Test
    public void parseFirstIpv4_skipsCnameAndReturnsARecord() {
        String json = "{"
                + "\"Status\":0,"
                + "\"Answer\":["
                + "  {\"name\":\"mhoevzdipytoclepbiss.supabase.co.\",\"type\":5,\"TTL\":60,\"data\":\"supabase-edge.example.net.\"},"
                + "  {\"name\":\"supabase-edge.example.net.\",\"type\":1,\"TTL\":60,\"data\":\"104.18.38.10\"}"
                + "]}";
        assertEquals("104.18.38.10", DohHttps.parseFirstIpv4(json));
    }

    @Test
    public void parseFirstIpv4_returnsNullOnMissingOrInvalidData() {
        assertNull(DohHttps.parseFirstIpv4(""));
        assertNull(DohHttps.parseFirstIpv4("{}"));
        assertNull(DohHttps.parseFirstIpv4("{\"Answer\":[{\"type\":1,\"data\":\"not-an-ip\"}]}"));
    }
}
