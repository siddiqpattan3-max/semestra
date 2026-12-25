package com.scrollguard.focus;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class CommunityClientTest {
    @Test
    public void extractInviteCode_handlesRawCodeAndDeepLink() {
        assertEquals("VTUHUB25", CommunityClient.extractInviteCode("vtuhub25"));
        assertEquals("SEM8F21A", CommunityClient.extractInviteCode("semestra://join?code=sem8f21a"));
        assertEquals("TEAM-1", CommunityClient.extractInviteCode("https://semestra.app/join?code=team-1"));
        assertEquals("", CommunityClient.extractInviteCode("   "));
    }

    @Test
    public void inviteLink_formatsSchemeUri() {
        assertEquals("semestra://join?code=VTUHUB25", CommunityClient.inviteLink("vtuhub25"));
    }

    @Test
    public void usernameValidation_enforcesLowercaseUniqueFormat() {
        assertEquals("abubacker_08", CommunityClient.normalizeUsername(" @Abubacker_08 "));
        assertTrue(CommunityClient.isValidUsername("abubacker_08"));
        assertFalse(CommunityClient.isValidUsername("ab"));
        assertFalse(CommunityClient.isValidUsername("bad name!"));
    }
}
