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

import dev.waterdog.waterdogpe.player.ProxiedPlayer;
import lombok.Getter;
import net.cubespace.Yamler.Config.Comment;
import net.cubespace.Yamler.Config.Path;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Getter
public class RestrictedProtocolsSettings extends SettingsSection {

    @Path("protocols")
    @Comment("Protocol numbers only players with the permission can join with, e.g. [2259] for 26.70")
    private List<Integer> protocols = new ArrayList<>();

    @Path("permission")
    private String permission = "waterdog.protocol.restricted";

    @Path("message")
    @Comment("Disconnect message for everyone else. A translation key is shown in the player's language")
    private String message = "disconnectionScreen.outdatedServer";

    @Override
    @SuppressWarnings("rawtypes")
    public void loadFromMap(Map section, Class clazz) throws Exception {
        super.loadFromMap(section, clazz);
        // Yamler keeps list entries as YAML parsed them, so a quoted "2259" would never match
        List<Integer> parsed = new ArrayList<>(this.protocols.size());
        for (Object entry : (List<?>) this.protocols) {
            parsed.add(Integer.parseInt(String.valueOf(entry).trim()));
        }
        this.protocols = parsed;
    }

    public boolean allows(ProxiedPlayer player) {
        return !this.protocols.contains(player.getProtocol().getProtocol()) || player.hasPermission(this.permission);
    }
}
