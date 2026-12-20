package handlers.bypass.communityboard;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.groups.PartyDistributionType;
import org.l2jmobius.gameserver.managers.phantom.PhantomHunterManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomPromises;
import org.l2jmobius.gameserver.managers.phantom.PhantomRecent;
import org.l2jmobius.gameserver.managers.phantom.PhantomRecentHistory.Entry;
import org.l2jmobius.gameserver.network.clientpackets.RequestFriendInvite;
import org.l2jmobius.gameserver.network.clientpackets.RequestJoinParty;

/** Личная страница Alt+B. Никаких имён, координат или идентификаторов аккаунта в командах. */
final class L2HubRecent
{
	static final String COMMAND = "_bbshubrecent";
	private static final String[] FILTERS = {"all", "hunt", "raid", "trade", "healer", "tank", "fighter", "mage", "archer", "dagger", "summoner"};
	private static final String[] RU = {"Все", "Охота", "Рейды", "Торговля", "Лекарь", "Танк", "Воин", "Маг", "Лучник", "Кинжал", "Призыватель"};
	private static final String[] EN = {"All", "Hunts", "Raids", "Trade", "Healer", "Tank", "Fighter", "Mage", "Archer", "Dagger", "Summoner"};
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.systemDefault());
	private static final int PAGE = 4;
	private static final Map<Player, Long> LAST = new WeakHashMap<>();

	private L2HubRecent()
	{
	}

	private static int number(String[] args, int index)
	{
		try
		{
			return args.length > index ? Math.max(0, Integer.parseInt(args[index])) : 0;
		}
		catch (NumberFormatException ignored)
		{
			return 0;
		}
	}

	private static String button(String title, String args, int width)
	{
		return "<td>" + L2HubBoard.button(title, COMMAND + " " + args, width) + "</td>";
	}

	private static String label(String key, boolean en)
	{
		for (int i = 0; i < FILTERS.length; i++)
		{
			if (FILTERS[i].equals(key))
			{
				return en ? EN[i] : RU[i];
			}
		}
		return "";
	}

	private static String summary(Entry row, boolean en)
	{
		return "<font color=\"FFD47A\">" + row.name() + "</font> · " + label(row.role(), en) + " · " + DATE.format(Instant.ofEpochMilli(row.time()))
			+ "<br1>" + label(row.kind(), en) + " (" + row.count() + ") · " + row.place();
	}

	static String content(Player viewer, String[] args, boolean en)
	{
		final int requested = number(args, 1);
		final int filter = requested < FILTERS.length ? requested : 0;
		final List<Entry> rows = PhantomRecent.history(viewer).select(FILTERS[filter]);
		final int last = Math.max(0, (rows.size() - 1) / PAGE);
		final int page = Math.min(last, number(args, 2));
		final int id = number(args, 3);
		final String base = filter + " " + page;
		for (Entry row : rows)
		{
			if (row.id() == id)
			{
				return detail(viewer, row, base, args.length == 5 ? args[4] : "", en);
			}
		}
		final StringBuilder out = new StringBuilder();
		out.append("<font color=\"CDB67F\">").append(label(FILTERS[filter], en)).append(" · ").append(page + 1).append(" / ").append(last + 1).append("</font><br>");
		for (int i = 0; i < FILTERS.length; i++)
		{
			if ((i % 4) == 0)
			{
				out.append("<table><tr>");
			}
			out.append(button(en ? EN[i] : RU[i], Integer.toString(i), 116));
			if (((i % 4) == 3) || (i == FILTERS.length - 1))
			{
				out.append("</tr></table>");
			}
		}
		out.append("<br>");
		if (rows.isEmpty())
		{
			out.append(en ? "No matches yet. Hunt together or finish a trade." : "Здесь пока пусто. Поохотьтесь в группе или завершите сделку.");
		}
		for (int i = page * PAGE; i < Math.min(rows.size(), (page + 1) * PAGE); i++)
		{
			final Entry row = rows.get(i);
			out.append("<table width=500><tr><td width=390>").append(summary(row, en)).append("</td>")
				.append(button(en ? "Contact" : "Связаться", base + " " + row.id(), 98)).append("</tr></table><br>");
		}
		out.append("<table><tr>");
		if (page > 0)
		{
			out.append(button(en ? "Previous" : "Назад", filter + " " + (page - 1), 98));
		}
		out.append("<td>").append(L2HubBoard.button(en ? "World" : "Мир", L2HubBoard.WORLD, 90)).append("</td>");
		if (page < last)
		{
			out.append(button(en ? "Next" : "Далее", filter + " " + (page + 1), 98));
		}
		return out.append("</tr></table>").toString();
	}

	private static boolean ready(Player viewer)
	{
		synchronized (LAST)
		{
			final long now = System.nanoTime();
			final Long last = LAST.get(viewer);
			if ((last != null) && ((now - last) < 3000000000L))
			{
				return false;
			}
			LAST.put(viewer, now);
			return true;
		}
	}

	private static String detail(Player viewer, Entry row, String base, String action, boolean en)
	{
		final StringBuilder out = new StringBuilder(summary(row, en)).append("<br><br>");
		final Player other = World.getPlayer(row.id());
		if (PhantomRecent.visible(viewer, other) && row.name().equals(other.getName()) && (PhantomManager.getInstance().isPhantom(other) || !other.isInOfflineMode()))
		{
			if (PhantomHunterManager.getInstance().isHunter(other) && PhantomPromises.getInstance().isOpen(other, viewer))
			{
				out.append(en ? "You agreed to hunt together again.<br>" : "Вы договорились снова пойти на охоту.<br>");
			}
			out.append(en ? "Whisper in chat: " : "Личное сообщение в чате: ").append("\"").append(row.name()).append(en ? " hello<br>" : " привет<br>");
			if ("party".equals(action) || "friend".equals(action))
			{
				if (viewer.isProcessingRequest() || viewer.isInOlympiadMode() || viewer.isInStoreMode() || viewer.isAlikeDead() || !ready(viewer))
				{
					out.append(en ? "Try again later.<br>" : "Попробуйте чуть позже.<br>");
				}
				else if ("party".equals(action))
				{
					RequestJoinParty.invite(viewer, other, PartyDistributionType.FINDERS_KEEPERS);
				}
				else
				{
					RequestFriendInvite.invite(viewer, other);
				}
			}
			final String prefix = base + " " + row.id();
			out.append("<table><tr>").append(button(en ? "Invite to party" : "Позвать в группу", prefix + " party", 170));
			if (!viewer.getFriendList().contains(row.id()))
			{
				out.append(button(en ? "Add friend" : "В друзья", prefix + " friend", 130));
			}
			out.append("</tr></table>");
		}
		else
		{
			out.append(en ? "Unavailable right now." : "Сейчас недоступен.");
		}
		return out.append("<br><table><tr>").append(button(en ? "Back" : "К списку", base, 110)).append("</tr></table>").toString();
	}
}
