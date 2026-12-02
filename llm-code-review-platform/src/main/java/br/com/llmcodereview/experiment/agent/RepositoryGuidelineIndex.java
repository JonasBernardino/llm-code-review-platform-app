package br.com.llmcodereview.experiment.agent;

import java.util.*;
import java.util.regex.Pattern;

/** Literal, source-preserving sections. Collector markdown containers are not code examples. */
final class RepositoryGuidelineIndex {
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final Pattern FENCE = Pattern.compile("^(`{3,}|~{3,})(.*)$");
    private static final Set<String> STOP = Set.of("the","and","for","with","that","this","from","into",
            "when","where","have","has","was","were","will","would","should","could","about","after",
            "before","only","then","than","line","lines","code","diff","pull","request","issue","task",
            "json","repo","repository","comment","does","documented","guidelines","review","available",
            "following","provided","context","function","public","specific","whether","regarding");
    private final List<Section> sections;
    private final Map<Section,Set<String>> sectionWords = new HashMap<>();

    RepositoryGuidelineIndex(String text) {
        sections = parse(text);
        sections.forEach(s -> sectionWords.put(s,new HashSet<>(terms(s.heading()+" "+String.join("\n",s.lines())))));
    }

    record Section(String heading, String source, List<String> lines, boolean directoryMap, int firstLine) {}
    record Match(Section section, double score) {}

    static List<String> terms(String text) {
        if (text == null) return List.of();
        String expanded = text.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        var result = new LinkedHashSet<String>();
        var matcher = Pattern.compile("[a-z][a-z0-9]{2,}").matcher(expanded);
        while (matcher.find()) if (!STOP.contains(matcher.group())) result.add(matcher.group());
        return List.copyOf(result);
    }

    List<Match> ranked(String query) {
        List<String> terms = terms(query).stream().limit(96).toList();
        if (terms.isEmpty()) return List.of();
        List<Section> candidates = sections.stream().filter(s -> !s.directoryMap() && !s.lines().isEmpty())
                .filter(s -> !s.heading().matches("(?i)Technical System Context:.*|[0-9]+\\. Core Dependencies.*|[0-9]+\\. Architecture.*Design Rules.*")).toList();
        double average = candidates.stream().mapToInt(s -> sectionWords.get(s).size()).average().orElse(1);
        List<Match> result = new ArrayList<>();
        for (Section section : candidates) {
            String heading = section.heading().toLowerCase(Locale.ROOT);
            Set<String> words = sectionWords.get(section);
            double score = 0;
            for (String term : terms) {
                if (!words.contains(term) && !heading.contains(term)) continue;
                long frequency = candidates.stream().filter(s -> sectionWords.get(s).contains(term)).count();
                double idf = Math.log(1 + (candidates.size() - frequency + .5) / (frequency + .5));
                score += idf / (.35 + .65 * Math.max(1,words.size()) / Math.max(1,average));
                if (heading.contains(term)) score += idf;
            }
            if (score > 0) {
                // Down-rank administrative matches; do not erase API/security/contribution rules.
                if (heading.matches(".*(onboarding|offboarding|sponsor|code of conduct|license|badge).*")) score *= .15;
                result.add(new Match(section, score));
            }
        }
        result.sort(Comparator.comparingDouble(Match::score).reversed().thenComparingInt(m -> m.section().firstLine()));
        return List.copyOf(result);
    }

    String retrieve(String query, int maxChars) {
        List<Match> matches = ranked(query);
        if (matches.isEmpty()) return "No relevant repository guidelines found. NO_MATCH is unresolved, not approval or rejection. This tool cannot resolve source symbols or callers.";
        StringBuilder result = new StringBuilder("Repository review brief — literal excerpts, not a technical verdict.\n");
        List<String> words = terms(query);
        for (Match match : matches.stream().limit(3).toList()) {
            Section s = match.section();
            result.append("\n## ").append(s.heading()).append("\nSource: ").append(s.source())
                    .append("; document line ").append(s.firstLine()).append('\n');
            int remaining = maxChars - result.length() - 100;
            if (remaining < 100) break;
            result.append(excerpt(s.lines(), words, Math.min(1600, remaining))).append('\n');
        }
        return result.length() <= maxChars ? result.toString() : result.substring(0,maxChars)+"\n[Excerpt truncated]";
    }

    private String excerpt(List<String> lines, List<String> terms, int max) {
        String whole = String.join("\n",lines);
        if (whole.length() <= max) return whole;
        int best = 0, score = -1;
        for (int i=0;i<lines.size();i++) {
            String line = lines.get(i).toLowerCase(Locale.ROOT);
            int current = (int)terms.stream().filter(line::contains).count();
            if (current > score) { best=i;score=current; }
        }
        int start = Math.max(0,best-4);
        // Preserve the applicable TOML table or code fence even in a long config section.
        String scope = "";
        for (int i=0;i<start;i++) if (lines.get(i).strip().matches("\\[.*\\]") || lines.get(i).strip().startsWith("```")) scope=lines.get(i);
        String text = (start>0?"[Earlier lines omitted]\n"+scope+"\n":"") + String.join("\n",lines.subList(start,lines.size()));
        if (text.length() <= max) return text;
        int end = text.lastIndexOf('\n',max-35);
        return text.substring(0,end>0?end:max-35)+"\n[Later lines omitted]";
    }

    List<Section> sections() { return sections; }

    private static List<Section> parse(String content) {
        List<Section> result = new ArrayList<>();
        List<String> body = new ArrayList<>();
        String heading="General guidelines", source="repository document", fence="";
        boolean wrapper=false, map=false;
        int first=1;
        String[] lines=content.split("\\r?\\n",-1);
        for(int i=0;i<lines.length;i++) {
            String line=lines[i].strip();
            var f=FENCE.matcher(line);
            if(f.matches()) {
                String marker=f.group(1), info=f.group(2).strip();
                if(fence.isEmpty() && info.equalsIgnoreCase("markdown") && source.endsWith(".md")) { wrapper=true;continue; }
                if(fence.isEmpty() && wrapper && info.isEmpty() && wrapperEndsHere(lines,i)) { wrapper=false;continue; }
                if(fence.isEmpty()) fence=marker;
                else if(marker.charAt(0)==fence.charAt(0) && marker.length()>=fence.length() && info.isEmpty()) fence="";
                body.add(lines[i]);continue;
            }
            var h=HEADING.matcher(line);
            if(fence.isEmpty() && h.matches()) {
                if(!body.isEmpty()) result.add(new Section(heading,source,List.copyOf(body),map,first));
                body.clear();heading=h.group(2);first=i+2;
                if(heading.matches("(?i).*Project Map.*")) map=true;
                if(heading.matches("(?i).*Core Dependencies.*|.*Architecture.*Design Rules.*")) map=false;
                if(heading.matches("(?i)(Source|File):.*")) {
                    source=heading.substring(heading.indexOf(':')+1).replace("`","").strip();wrapper=false;
                }
            } else body.add(lines[i]);
        }
        if(!body.isEmpty()) result.add(new Section(heading,source,List.copyOf(body),map,first));
        return List.copyOf(result);
    }

    private static boolean wrapperEndsHere(String[] lines,int at) {
        for(int i=at+1;i<lines.length;i++) {
            String next=lines[i].strip();
            if(next.isEmpty() || next.equals("---")) continue;
            return next.matches("(?i)#{2,3}\\s+(Source:|File:|[0-9]+\\.).*");
        }
        return true;
    }
}
