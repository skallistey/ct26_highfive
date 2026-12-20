package custom.L2HubKitBoxes;

import org.l2jmobius.gameserver.mechanics.events.Containers;
import org.l2jmobius.gameserver.mechanics.events.EventType;
import org.l2jmobius.gameserver.mechanics.events.holders.actor.player.OnPlayerLevelChanged;
import org.l2jmobius.gameserver.mechanics.events.holders.actor.player.OnPlayerLogin;
import org.l2jmobius.gameserver.mechanics.events.listeners.ConsumerEventListener;

import handlers.bypass.communityboard.L2HubKits;

/**
 * L2Hub: коробки стартовых наборов живым игрокам: на входе в игру и при новом уровне ({@link L2HubKits#giveBox}).
 * @author L2Hub
 */
public class L2HubKitBoxes
{
	private static final L2HubKitBoxes OWNER = new L2HubKitBoxes();

	public static void main(String[] args)
	{
		Containers.Global().addListener(new ConsumerEventListener(Containers.Global(), EventType.ON_PLAYER_LOGIN, (OnPlayerLogin event) -> L2HubKits.giveBox(event.getPlayer()), OWNER));
		Containers.Global().addListener(new ConsumerEventListener(Containers.Global(), EventType.ON_PLAYER_LEVEL_CHANGED, (OnPlayerLevelChanged event) -> L2HubKits.giveBox(event.getPlayer()), OWNER));
	}
}
