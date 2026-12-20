package handlers.bypass.communityboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.l2jmobius.gameserver.data.xml.NpcData;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.actor.enums.npc.RaidBossStatus;
import org.l2jmobius.gameserver.entity.actor.templates.NpcTemplate;
import org.l2jmobius.gameserver.entity.spawns.Spawn;
import org.l2jmobius.gameserver.managers.GrandBossManager;
import org.l2jmobius.gameserver.managers.RaidBossSpawnManager;
import org.l2jmobius.gameserver.util.StatSet;

/**
 * L2Hub: статус рейд-боссов на доске Alt+B (раздел «Мир»).
 * <ul>
 * <li>_bbshubraids [от] [страница] — рейд-боссы и эпики по уровню: жив, мёртв или не появился (например, ночной босс днём). Время возрождения не показывается.</li>
 * <li>_bbshubraids map &lt;id&gt; [от] [страница] — метка на карте.</li>
 * </ul>
 * Эпик мёртв, пока не вышел его {@code respawn_time}: значения {@code status} у каждого эпика свои.
 */
public final class L2HubRaids
{
	public static final String COMMAND = "_bbshubraids";

	private static final int PER_PAGE = 14;
	private static final int ALIVE = 1;
	private static final int DEAD = 0;
	private static final int WAITING = -1;
	private static final int[] BANDS =
	{
		0,
		20,
		30,
		40,
		50,
		60,
		70,
		80
	};

	private record Boss(int npcId, int level, int state, boolean epic)
	{
	}

	private L2HubRaids()
	{
	}

	public static String content(Player player, String[] args)
	{
		int at = 1;
		if ((args.length > 2) && args[1].equalsIgnoreCase("map"))
		{
			mark(player, number(args, 2, 0));
			at = 3;
		}
		final int from = number(args, at, 0);
		final List<Boss> all = bosses();
		final List<Boss> shown = new ArrayList<>();
		int alive = 0;
		int dead = 0;
		for (Boss boss : all)
		{
			alive += boss.state == ALIVE ? 1 : 0;
			dead += boss.state == DEAD ? 1 : 0;
			if (inBand(boss.level, from))
			{
				shown.add(boss);
			}
		}

		final StringBuilder sb = new StringBuilder(4096);
		sb.append(L2HubBoard.tr("Живых: ")).append(alive).append(L2HubBoard.tr(", мёртвых: ")).append(dead).append("<br><table width=520><tr>");
		for (int band : BANDS)
		{
			final String label = band == 0 ? L2HubBoard.tr("Все") : band == 80 ? "80+" : band + "-" + (band + 9);
			sb.append("<td width=65 align=center>");
			sb.append(band == from ? "<font color=\"LEVEL\">" + label + "</font>" : L2HubBoard.button(label, COMMAND + " " + band, 60));
			sb.append("</td>");
		}
		sb.append("</tr></table><br>");
		if (shown.isEmpty())
		{
			return sb.append("<font color=\"808080\">").append(L2HubBoard.tr("Таких здесь нет.")).append("</font><br><br>").append(L2HubBoard.button(L2HubBoard.tr("Назад"), L2HubBoard.WORLD, 80)).toString();
		}

		final int pages = Math.max(1, (shown.size() + PER_PAGE - 1) / PER_PAGE);
		final int page = Math.max(1, Math.min(number(args, at + 1, 1), pages));
		sb.append("<table width=520><tr><td width=50 align=center><font color=\"B09878\">").append(L2HubBoard.tr("Ур.")).append("</font></td><td width=270><font color=\"B09878\">").append(L2HubBoard.tr("Босс")).append("</font></td><td width=110 align=center><font color=\"B09878\">").append(L2HubBoard.tr("Статус")).append("</font></td><td width=90></td></tr>");
		for (Boss boss : shown.subList((page - 1) * PER_PAGE, Math.min(shown.size(), page * PER_PAGE)))
		{
			sb.append("<tr><td width=50 align=center>").append(boss.level).append("</td><td width=270>&@").append(boss.npcId).append(';');
			if (boss.epic)
			{
				sb.append(" <font color=\"LEVEL\">").append(L2HubBoard.tr("эпик")).append("</font>");
			}
			sb.append("</td><td width=110 align=center>").append(state(boss.state)).append("</td><td width=90 align=center>");
			sb.append(L2HubBoard.button(L2HubBoard.tr("На карте"), COMMAND + " map " + boss.npcId + " " + from + " " + page, 80)).append("</td></tr>");
		}
		sb.append("</table>");
		// Подписи кнопок — словами: сущности вроде &lt;&lt; клиент в value кнопки не расшифровывает и пишет как есть.
		sb.append("<br><table width=520><tr><td width=120>").append(L2HubBoard.button(L2HubBoard.tr("Назад"), L2HubBoard.WORLD, 80)).append("</td>");
		if (pages > 1)
		{
			sb.append("<td width=100 align=center>");
			if (page > 1)
			{
				sb.append(L2HubBoard.button(L2HubBoard.tr("Пред."), COMMAND + " " + from + " " + (page - 1), 60));
			}
			sb.append("</td><td width=100 align=center>").append(page).append(" / ").append(pages).append("</td><td width=100 align=center>");
			if (page < pages)
			{
				sb.append(L2HubBoard.button(L2HubBoard.tr("След."), COMMAND + " " + from + " " + (page + 1), 60));
			}
			sb.append("</td>");
		}
		sb.append("<td></td></tr></table>");
		return sb.toString();
	}

	/**
	 * @return живых, мёртвых, не появившихся: для самопроверки
	 */
	public static int[] counts()
	{
		final int[] out = new int[3];
		for (Boss boss : bosses())
		{
			out[boss.state == ALIVE ? 0 : boss.state == DEAD ? 1 : 2]++;
		}
		return out;
	}

	private static List<Boss> bosses()
	{
		final List<Boss> out = new ArrayList<>();
		final RaidBossSpawnManager raids = RaidBossSpawnManager.getInstance();
		for (int npcId : raids.getSpawns().keySet())
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(npcId);
			if (template != null)
			{
				final RaidBossStatus status = raids.getRaidBossStatusId(npcId);
				out.add(new Boss(npcId, template.getLevel(), status == RaidBossStatus.ALIVE ? ALIVE : status == RaidBossStatus.DEAD ? DEAD : WAITING, false));
			}
		}
		final GrandBossManager epics = GrandBossManager.getInstance();
		final long now = System.currentTimeMillis();
		for (int npcId : epics.getBossIds())
		{
			final NpcTemplate template = NpcData.getInstance().getTemplate(npcId);
			final StatSet info = epics.getStatSet(npcId);
			if ((template != null) && (info != null))
			{
				out.add(new Boss(npcId, template.getLevel(), info.getLong("respawn_time", 0) > now ? DEAD : ALIVE, true));
			}
		}
		out.sort(Comparator.comparingInt(Boss::level).thenComparingInt(Boss::npcId));
		return out;
	}

	private static boolean inBand(int level, int from)
	{
		return (from == 0) || ((level >= from) && ((from == 80) || (level < (from + 10))));
	}

	private static String state(int state)
	{
		switch (state)
		{
			case ALIVE:
			{
				return "<font color=\"7CD37C\">" + L2HubBoard.tr("жив") + "</font>";
			}
			case DEAD:
			{
				return "<font color=\"D37C7C\">" + L2HubBoard.tr("мёртв") + "</font>";
			}
			default:
			{
				return "<font color=\"909090\">" + L2HubBoard.tr("не появился") + "</font>";
			}
		}
	}

	private static void mark(Player player, int npcId)
	{
		final Spawn spawn = RaidBossSpawnManager.getInstance().getSpawns().get(npcId);
		if (spawn != null)
		{
			L2HubFind.mark(player, spawn.getX(), spawn.getY(), spawn.getZ());
			return;
		}
		final StatSet info = GrandBossManager.getInstance().getStatSet(npcId);
		if ((info != null) && ((info.getInt("loc_x", 0) != 0) || (info.getInt("loc_y", 0) != 0)))
		{
			L2HubFind.mark(player, info.getInt("loc_x", 0), info.getInt("loc_y", 0), info.getInt("loc_z", 0));
			return;
		}
		player.sendMessage(L2HubBoard.tr("Место этого босса неизвестно."));
	}

	private static int number(String[] args, int at, int fallback)
	{
		try
		{
			return args.length > at ? Integer.parseInt(args[at]) : fallback;
		}
		catch (NumberFormatException e)
		{
			return fallback;
		}
	}
}
