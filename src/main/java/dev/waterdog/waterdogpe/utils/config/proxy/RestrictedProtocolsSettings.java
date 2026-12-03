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
import net.cubespace.Yamler.Config.Comments;
import net.cubespace.Yamler.Config.Path;

import java.util.ArrayList;
import java.util.List;

/**
 * Protocol versions only some players may join with, such as a new Minecraft version that is not open to everyone yet.
 */
@Getter
public class RestrictedProtocolsSettings extends SettingsSection {

    @Path("protocols")
    @Comments({
            "Protocol numbers that only players with the permission below can join with, e.g. [2259] for 26.70.",
            "Any other supported version stays open to everyone."
    })
    private List<Integer> protocols = new ArrayList<>();

    @Path("permission")
    @Comment("The permission that lets a player join with a restricted protocol")
    private String permission = "waterdog.protocol.restricted";

    @Path("message")
    @Comment("The disconnect message for everyone else. A translation key such as disconnectionScreen.outdatedServer is shown in the player's language")
    private String message = "disconnectionScreen.outdatedServer";

    /**
     * Whether the player may stay on the protocol it logged in with. Permissions are only known once
     * PlayerLoginEvent has completed, as permission plugins load the player during it.
     */
    public boolean allows(ProxiedPlayer player) {
        return !this.protocols.contains(player.getProtocol().getProtocol()) || player.hasPermission(this.permission);
    }
}
