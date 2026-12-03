/*
 * Copyright 2026 WaterdogTEAM
 * Licensed under the GNU General Public License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.gnu.org/licenses/old-licenses/gpl-2.0.html
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.waterdog.waterdogpe.utils.config.proxy;

import dev.waterdog.waterdogpe.network.protocol.ProtocolVersion;
import dev.waterdog.waterdogpe.player.ProxiedPlayer;
import net.cubespace.Yamler.Config.InvalidConfigurationException;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class RestrictedProtocolsSettingsTest {

    private static RestrictedProtocolsSettings load(String text) throws Exception {
        File file = Files.createTempDirectory("waterdog-config").resolve("config.yml").toFile();
        Files.writeString(file.toPath(), text);
        ProxyConfig config = new ProxyConfig(file);
        config.init();
        return config.getRestrictedProtocols();
    }

    private static ProxiedPlayer player(ProtocolVersion protocol, String permission) {
        ProxiedPlayer player = mock(ProxiedPlayer.class);
        when(player.getProtocol()).thenReturn(protocol);
        if (permission != null) {
            when(player.hasPermission(permission)).thenReturn(true);
        }
        return player;
    }

    @Test
    public void listedProtocolsNeedThePermission() throws Exception {
        RestrictedProtocolsSettings settings = load("""
                restricted_protocols:
                  protocols: [%d]
                  permission: staff.preview
                """.formatted(ProtocolVersion.MINECRAFT_PE_1_26_60.getProtocol()));

        assertFalse(settings.allows(player(ProtocolVersion.MINECRAFT_PE_1_26_60, null)));
        assertFalse(settings.allows(player(ProtocolVersion.MINECRAFT_PE_1_26_60, "waterdog.protocol.restricted")));
        assertTrue(settings.allows(player(ProtocolVersion.MINECRAFT_PE_1_26_60, "staff.preview")));
        assertTrue(settings.allows(player(ProtocolVersion.MINECRAFT_PE_1_26_50, null)));
    }

    @Test
    public void quotedProtocolsAreRestrictedToo() throws Exception {
        RestrictedProtocolsSettings settings = load("""
                restricted_protocols:
                  protocols: ['%d']
                """.formatted(ProtocolVersion.MINECRAFT_PE_1_26_60.getProtocol()));

        assertFalse(settings.allows(player(ProtocolVersion.MINECRAFT_PE_1_26_60, null)));
    }

    @Test
    public void protocolsThatAreNotNumbersFailTheLoad() {
        assertThrows(InvalidConfigurationException.class, () -> load("""
                restricted_protocols:
                  protocols: [latest]
                """));
    }
}
