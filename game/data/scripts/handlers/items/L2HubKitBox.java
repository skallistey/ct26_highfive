package handlers.items;

import org.l2jmobius.gameserver.entity.actor.Playable;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.handler.IItemHandler;
import org.l2jmobius.gameserver.network.SystemMessageId;

import handlers.bypass.communityboard.L2HubKits;

/**
 * L2Hub: двойной клик по коробке стартового набора ({@link L2HubKits#openBox}).
 * @author L2Hub
 */
public class L2HubKitBox implements IItemHandler
{
	@Override
	public boolean onItemUse(Playable playable, Item item, boolean forceUse)
	{
		if (!playable.isPlayer())
		{
			playable.sendPacket(SystemMessageId.YOUR_PET_CANNOT_CARRY_THIS_ITEM);
			return false;
		}
		return L2HubKits.openBox(playable.asPlayer(), item);
	}
}
