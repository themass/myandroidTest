package com.openapi.data.vpn;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openapi.data.remote.ProxyLinkSelector;
import com.openapi.data.remote.ShareLinkParser;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ProxyFallbackChainTest {

    private static ProxyLinkSelector.Candidate candidate(String protocol, String link) throws Exception {
        return new ProxyLinkSelector.Candidate(protocol, link, ShareLinkParser.parse(link));
    }

    private static List<ProxyLinkSelector.Candidate> threeCandidates() throws Exception {
        List<ProxyLinkSelector.Candidate> list = new ArrayList<>();
        list.add(candidate("trojan", "trojan://pw@a.example.com:8443?sni=a.example.com#a"));
        list.add(candidate("hysteria2", "hysteria2://pw@b.example.com:8444?sni=b.example.com#b"));
        list.add(candidate("shadowsocks",
                "ss://Y2hhY2hhMjAtaWV0Zi1wb2x5MTMwNTpwYXNz@c.example.com:8388#c"));
        return list;
    }

    /** 失败驱动下的完整顺序：每条先试一次、失败后再试一次，最多再换两条。 */
    @Test
    public void retriesOnceThenSwitchesAtMostTwice() throws Exception {
        List<String> tried = new ArrayList<>();
        ProxyFallbackChain chain = new ProxyFallbackChain(threeCandidates(),
                c -> tried.add(c.protocol));
        chain.connectNext();
        while (chain.hasNext()) {
            chain.connectNext();
        }
        chain.connectNext();
        assertEquals(java.util.Arrays.asList(
                "trojan", "trojan",
                "hysteria2", "hysteria2",
                "shadowsocks", "shadowsocks"), tried);
        assertFalse(chain.hasNext());
        assertEquals("shadowsocks", chain.current().protocol);
    }

    @Test
    public void stopsAfterTwoSwitchesEvenWhenMoreLinesExist() throws Exception {
        List<ProxyLinkSelector.Candidate> list = new ArrayList<>(threeCandidates());
        list.add(candidate("vmess", "vmess://eyJ2IjoiMiIsInBzIjoidiIsImFkZCI6ImQuZXhhbXBsZS5jb20iLCJwb3J0IjoiODg4MCIsImlkIjoiMTExMTExMTEtMTExMS0xMTExLTExMTEtMTExMTExMTExMTExIiwiYWlkIjoiMCIsInNjeSI6ImF1dG8iLCJuZXQiOiJ3cyIsInR5cGUiOiJub25lIiwiaG9zdCI6IiIsInBhdGgiOiIvdGVzdCIsInRscyI6IiJ9"));
        List<String> tried = new ArrayList<>();
        ProxyFallbackChain chain = new ProxyFallbackChain(list, c -> tried.add(c.protocol));
        chain.connectNext();
        while (chain.hasNext()) {
            chain.connectNext();
        }
        assertFalse(tried.contains("vmess"));
        assertEquals(6, tried.size());
        assertEquals("shadowsocks", chain.current().protocol);
    }

    @Test
    public void hasNextStaysTrueUntilTheRetryIsUsed() throws Exception {
        ProxyFallbackChain chain = new ProxyFallbackChain(threeCandidates(), c -> { });
        assertTrue(chain.hasNext());
        chain.connectNext();
        assertEquals("trojan", chain.current().protocol);
        assertTrue(chain.hasNext());
        chain.connectNext();
        assertEquals("trojan", chain.current().protocol);
        assertTrue(chain.hasNext());
        chain.connectNext();
        assertEquals("hysteria2", chain.current().protocol);
    }

    /** 只有真正换线路那一步才算切换：首连和对同一条线路的重试都不算。 */
    @Test
    public void onlyRealLineChangesCountAsSwitch() throws Exception {
        ProxyFallbackChain chain = new ProxyFallbackChain(threeCandidates(), c -> { });
        chain.connectNext();                      // 首连 trojan
        assertFalse(chain.lastStepWasSwitch());
        chain.connectNext();                      // trojan 重试
        assertFalse(chain.lastStepWasSwitch());
        chain.connectNext();                      // → hysteria2
        assertTrue(chain.lastStepWasSwitch());
        chain.connectNext();                      // hysteria2 重试
        assertFalse(chain.lastStepWasSwitch());
        chain.connectNext();                      // → shadowsocks
        assertTrue(chain.lastStepWasSwitch());
    }

    @Test
    public void currentIsNullBeforeStart() throws Exception {
        ProxyFallbackChain chain = new ProxyFallbackChain(threeCandidates(), c -> { });
        assertNull(chain.current());
        chain.connectNext();
        assertEquals("trojan", chain.current().protocol);
    }

    @Test
    public void emptyChainHasNothingToTry() throws Exception {
        List<String> tried = new ArrayList<>();
        ProxyFallbackChain chain = new ProxyFallbackChain(new ArrayList<>(), c -> tried.add(c.protocol));
        assertFalse(chain.hasNext());
        chain.connectNext();
        assertTrue(tried.isEmpty());
        assertEquals(0, chain.size());
    }
}
