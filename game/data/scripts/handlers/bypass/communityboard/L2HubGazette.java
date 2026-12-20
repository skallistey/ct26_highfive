package handlers.bypass.communityboard;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Газета High Five. Читаем снимок летописи, не забираем новости из очереди фантомов. */
public final class L2HubGazette
{
	public static final String COMMAND = "_bbshubpaper";
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd.MM.yyyy");
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
	private static final int PAGE = 5;
	private static final int DAYS = 7;

	// Учитываем только сообщения об успехе из PhantomEnchant.announce на обоих языках.
	private static final Pattern SUCCESS = Pattern.compile("\\S+ (?:заточила? .+ на|enchanted .+ to) \\+([0-9]{1,5})");

	private record Story(long time, String kind, int section, int rank, String text)
	{
	}

	private L2HubGazette()
	{
	}

	// В летописи v1 поля time, kind и text записаны первыми в фиксированном порядке.
	// Никакие значения из журнала не участвуют в командах кнопок.
	private static Story parse(String line)
	{
		if (!line.startsWith("{\"time\":") || (line.length() > 8192))
		{
			return null;
		}
		final int end = line.indexOf(",\"kind\":\"", 8);
		final int next = line.indexOf("\",\"text\":\"", end + 9);
		if ((end <= 8) || (next < end + 9))
		{
			return null;
		}
		final String kind = line.substring(end + 9, next);
		final int section = switch (kind)
		{
			case "epic_killed", "epic_spawned", "epic_raid", "raid_killed", "super_killed" -> 1;
			case "clan", "clan_war", "siege_taken", "siege_end", "siege_start", "siege_register", "sevensigns" -> 2;
			case "pvp_result", "pk", "elpies", "seasonal_start", "seasonal_end" -> 3;
			case "level", "profession", "enchant", "gone", "left", "back", "world_offline" -> 4;
			case "quarrel", "drop_fight", "scam" -> 5;
			default -> 0;
		};
		if (section == 0)
		{
			return null;
		}
		final int rank = switch (kind)
		{
			case "siege_taken", "epic_killed" -> 3;
			case "siege_end", "clan_war", "pvp_result", "raid_killed" -> 2;
			default -> 1;
		};
		final StringBuilder text = new StringBuilder();
		boolean truncated = false;
		for (int i = next + 10; i < line.length(); i++)
		{
			char c = line.charAt(i);
			if (c == '"')
			{
				if (!line.startsWith(",\"who\":", i + 1) || text.toString().isBlank())
				{
					return null;
				}
				final long time = Long.parseLong(line, 8, end, 10);
				return time > 0 ? new Story(time, kind, section, rank, text.toString().strip()) : null;
			}
			if (c == '\\')
			{
				if (++i >= line.length())
				{
					return null;
				}
				c = line.charAt(i);
				if (c == 'u')
				{
					if (i + 4 >= line.length())
					{
						return null;
					}
					c = (char) Integer.parseInt(line, i + 1, i + 5, 16);
					i += 4;
				}
				else if ((c != '"') && (c != '\\') && (c != '/'))
				{
					c = ' ';
				}
			}
			if (truncated)
			{
				continue;
			}
			if (text.length() < 180)
			{
				text.append(switch (c)
				{
					case '<' -> '(';
					case '>' -> ')';
					case '&' -> '+';
					case '"' -> '\'';
					default -> Character.isISOControl(c) ? ' ' : c;
				});
			}
			else
			{
				if (Character.isHighSurrogate(text.charAt(179)))
				{
					text.setLength(179);
				}
				text.append('…');
				truncated = true;
			}
		}
		return null;
	}

	// Считаем только видимые записи за дату. В летопись попадают не все попытки.
	private static void summarize(List<Story> issue, String kind, boolean en)
	{
		final boolean enchant = kind.equals("enchant");
		int count = 0;
		Story latest = null;
		Story best = null;
		int highest = 0;
		for (Story story : issue)
		{
			if (!kind.equals(story.kind()))
			{
				continue;
			}
			count++;
			if ((latest == null) || (story.time() > latest.time()))
			{
				latest = story;
			}
			if (enchant)
			{
				final var match = SUCCESS.matcher(story.text());
				if (match.matches())
				{
					final int level = Integer.parseInt(match.group(1));
					if ((level > highest) || ((level == highest) && (best != null) && (story.time() > best.time())))
					{
						best = story;
						highest = level;
					}
				}
			}
		}
		if (count < 2)
		{
			return;
		}
		final String topic = enchant ? (en ? "Enchanting" : "Заточка") : (en ? "Level gains" : "Новые уровни");
		final String label = best != null ? (en ? "Best" : "Лучшая") : (en ? "Latest" : "Последняя");
		final Story example = best != null ? best : latest;
		final String summary = topic + (en ? " · reports " : " · записей ") + count + ". " + label + " · " + example.text();
		issue.removeIf(story -> kind.equals(story.kind()));
		issue.add(new Story(example.time(), kind, example.section(), example.rank(), summary));
	}

	private static int number(String[] args, int index, int max)
	{
		if (index < args.length)
		{
			try
			{
				return Math.clamp(Integer.parseInt(args[index]), 0, max);
			}
			catch (NumberFormatException ignored)
			{
				// Невалидная ссылка возвращает на первую страницу.
			}
		}
		return 0;
	}

	private static String dayId(LocalDate day)
	{
		return day.format(DateTimeFormatter.BASIC_ISO_DATE);
	}

	private static String button(String title, String action, int width)
	{
		return L2HubBoard.button(title, action, width);
	}

	private static String footer(boolean en, String base, int page, int last, boolean archive)
	{
		final StringBuilder out = new StringBuilder("<br><table><tr>");
		if (page > 0)
		{
			out.append("<td>").append(button(en ? "Previous" : "Назад", COMMAND + " " + base + " " + (page - 1), 88)).append("</td>");
		}
		out.append("<td>").append(button(en ? "Today" : "Сегодня", COMMAND, 93)).append("</td>");
		if (!archive)
		{
			out.append("<td>").append(button(en ? "Archive" : "Архив", COMMAND + " archive", 86)).append("</td>");
		}
		out.append("<td>").append(button(en ? "World" : "Мир", L2HubBoard.WORLD, 74)).append("</td>");
		if (page < last)
		{
			out.append("<td>").append(button(en ? "Next" : "Далее", COMMAND + " " + base + " " + (page + 1), 88)).append("</td>");
		}
		return out.append("</tr></table>").toString();
	}

	static String content(List<String> entries, String[] args, boolean en, LocalDate today)
	{
		final ZoneId zone = ZoneId.systemDefault();
		final Map<LocalDate, List<Story>> issues = new TreeMap<>(Comparator.reverseOrder());
		for (String line : entries)
		{
			try
			{
				final Story story = parse(line);
				if (story != null)
				{
					final LocalDate date = Instant.ofEpochMilli(story.time()).atZone(zone).toLocalDate();
					if (!date.isAfter(today))
					{
						issues.computeIfAbsent(date, key -> new ArrayList<>()).add(story);
					}
				}
			}
			catch (NumberFormatException ignored)
			{
				// Одна повреждённая запись не закрывает выпуск.
			}
		}
		for (List<Story> issue : issues.values())
		{
			summarize(issue, "enchant", en);
			summarize(issue, "level", en);
		}
		if ((args.length > 1) && "archive".equalsIgnoreCase(args[1]))
		{
			return archive(issues, args, en);
		}
		LocalDate day = today;
		if (args.length > 1)
		{
			for (LocalDate date : issues.keySet())
			{
				if (dayId(date).equals(args[1]))
				{
					day = date;
					break;
				}
			}
			if (!dayId(day).equals(args[1]))
			{
				return archive(issues, new String[0], en);
			}
		}
		final List<Story> issue = issues.getOrDefault(day, List.of());
		final String[] labels = en ? new String[] {"Front page", "Hunts", "Clans", "Events", "People", "Gossip"}
			: new String[] {"Главное", "Охота", "Кланы", "События", "Жители", "Слухи"};
		final int requested = number(args, 2, Integer.MAX_VALUE);
		final int section = requested < labels.length ? requested : 0;
		final List<Story> stories = new ArrayList<>();
		final int[] counts = new int[labels.length];
		for (Story story : issue)
		{
			counts[story.section()]++;
			if (story.section() != 5)
			{
				counts[0]++;
			}
			if ((section == 0) ? (story.section() != 5) : (story.section() == section))
			{
				stories.add(story);
			}
		}
		stories.sort(Comparator.comparingLong(Story::time).reversed());
		if ((section == 0) && !stories.isEmpty())
		{
			final Story lead = Collections.max(stories, Comparator.comparingInt(Story::rank).thenComparingLong(Story::time));
			stories.remove(lead);
			stories.addFirst(lead);
		}
		final int last = Math.max(0, (stories.size() - 1) / PAGE);
		final int page = number(args, 3, last);
		final String base = dayId(day);
		final StringBuilder out = new StringBuilder(3500);
		out.append("<font color=\"CDB67F\">").append(day.format(DAY)).append(" · ").append(labels[section])
			.append(" · ").append(page + 1).append(" / ").append(last + 1).append("</font><br><table><tr>");
		for (int i = 0; i < labels.length; i++)
		{
			if ((i == 0) || (counts[i] > 0))
			{
				out.append("<td>").append(button(labels[i], COMMAND + " " + base + " " + i, 80)).append("</td>");
			}
		}
		out.append("</tr></table><br>");
		if (section == 5)
		{
			out.append(en ? "Tavern talk. Take these reports with a grain of salt.<br>" : "У стойки в таверне. Эти слухи стоит перепроверить.<br>");
		}
		if (stories.isEmpty())
		{
			out.append(en ? "No reports here yet. Read another section or browse the archive." : "Здесь пока тихо. Загляните в другую рубрику или в архив.");
		}
		out.append("<table width=500>");
		for (int i = page * PAGE; i < Math.min(stories.size(), (page + 1) * PAGE); i++)
		{
			final Story story = stories.get(i);
			final boolean lead = (i == 0) && (section == 0);
			out.append("<tr><td width=63 valign=top><font color=\"B09878\">").append(Instant.ofEpochMilli(story.time()).atZone(zone).format(CLOCK))
				.append("</font></td><td width=437><font color=\"").append(lead ? "FFD47A" : "D2C7B0").append("\">");
			if (lead)
			{
				out.append(labels[story.section()]).append(" · ");
			}
			out.append(story.text()).append("</font></td></tr><tr><td height=6></td></tr>");
		}
		out.append("</table>");
		if (day.equals(today))
		{
			out.append("<br><table><tr><td>").append(button(en ? "Raid bosses" : "Рейд-боссы", L2HubRaids.COMMAND, 145))
				.append("</td><td>").append(button(en ? "Clan wars" : "Войны кланов", "_bbshubwars", 145))
				.append("</td><td>").append(button(en ? "Events" : "Ивенты", "_bbshubevents", 145)).append("</td></tr></table>");
		}
		return out.append(footer(en, base + " " + section, page, last, false)).toString();
	}

	private static String archive(Map<LocalDate, List<Story>> issues, String[] args, boolean en)
	{
		final int last = Math.max(0, (issues.size() - 1) / DAYS);
		final int page = number(args, 2, last);
		final StringBuilder out = new StringBuilder(en ? "Archive · Last 200 world chronicle entries" : "Архив · По последним 200 записям летописи мира");
		if (issues.isEmpty())
		{
			out.append(en ? "<br>No issues yet." : "<br>Выпусков пока нет.");
		}
		out.append("<br><table width=380>");
		int index = 0;
		for (var entry : issues.entrySet())
		{
			if ((index >= page * DAYS) && (index < (page + 1) * DAYS))
			{
				out.append("<tr><td>").append(button(entry.getKey().format(DAY), COMMAND + " " + dayId(entry.getKey()), 150))
					.append("</td><td><font color=\"B09878\">").append(en ? "Reports · " : "Заметок · ").append(entry.getValue().size()).append("</font></td></tr>");
			}
			index++;
		}
		return out.append("</table>").append(footer(en, "archive", page, last, true)).toString();
	}
}
