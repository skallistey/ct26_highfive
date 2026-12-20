/*
 * This file is part of the L2J Mobius project.
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package handlers.bypass.communityboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
		
import org.l2jmobius.gameserver.cache.HtmCache;
import org.l2jmobius.gameserver.data.sql.CharInfoTable;
import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IParseBoardHandler;

/**
 * Friends board.
 * @author Zoey76
 */
public class FriendsBoard implements IParseBoardHandler
{
	private static final String[] COMMANDS =
	{
		"_friendlist",
		"_friendblocklist",
		"_bbsfriends" // L2Hub: так вкладку «Друзья» зовёт клиент (пакет ShowBoard)
	};
	
	@Override
	public String[] getCommandList()
	{
		return COMMANDS;
	}
	
	@Override
	public boolean onCommand(String command, Player player)
	{
		if (command.equals("_friendlist") || command.equals("_bbsfriends"))
		{
			CommunityBoardHandler.getInstance().addBypass(player, "Friends List", command);
			final String html = HtmCache.getInstance().getHtm(player, "data/html/CommunityBoard/friends_list.html");
			CommunityBoardHandler.separateAndSend(html.replace("%friend_list%", names(player.getFriendList())), player);
		}
		else if (command.equals("_friendblocklist"))
		{
			CommunityBoardHandler.getInstance().addBypass(player, "Ignore list", command);
			final String html = HtmCache.getInstance().getHtm(player, "data/html/CommunityBoard/friends_block_list.html");
			CommunityBoardHandler.separateAndSend(html.replace("%block_list%", names(player.getBlockList().getBlockList())), player);
		}
		
		return true;
	}
	
	/**
	 * L2Hub: страницы приходили с незаполненными %friend_list% и %block_list%. Список только для чтения, добавляют и убирают командами чата.
	 * @param ids персонажи
	 * @return таблица в три колонки: сначала те, кто в игре, они зелёные
	 */
	private static String names(Collection<Integer> ids)
	{
		final List<String> online = new ArrayList<>();
		final List<String> offline = new ArrayList<>();
		for (int id : ids)
		{
			final String name = CharInfoTable.getInstance().getNameById(id);
			if (name != null)
			{
				(World.getPlayer(id) != null ? online : offline).add(name);
			}
		}
		Collections.sort(online);
		Collections.sort(offline);

		final StringBuilder sb = new StringBuilder(1024).append("<table width=750>");
		int column = 0;
		for (int part = 0; part < 2; part++)
		{
			for (String name : part == 0 ? online : offline)
			{
				sb.append((column % 3) == 0 ? "<tr>" : "").append("<td width=250><font color=\"").append(part == 0 ? "88DD88" : "808080").append("\">").append(name).append("</font></td>").append((column % 3) == 2 ? "</tr>" : "");
				column++;
			}
		}
		return sb.append((column % 3) == 0 ? "" : "</tr>").append("</table>").toString();
	}
}
