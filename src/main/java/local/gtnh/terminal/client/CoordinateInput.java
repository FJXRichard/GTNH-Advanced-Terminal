package local.gtnh.terminal.client;

/** Small integer expression grammar. All three pasted coordinates commit together. */
final class CoordinateInput {
    private final String text;
    private int at;

    private CoordinateInput(String text) {
        this.text = text;
        if (text.isEmpty() || text.length() > 96) throw new NumberFormatException();
    }

    static int[] resolve(String value, int axis, int[] current, int ceiling) {
        String text = value.trim().replace('，',',').replace('；',';').replace('−','-');
        String[] args = text.split("\\s*[,;]\\s*",-1);
        if (args.length == 1) {
            String[] words = text.split("\\s+");
            if (words.length == 3 && !words[1].matches("[+*/-]")) args = words;
        }
        int[] result = current.clone();
        if (args.length != 1 && args.length != 3) throw new NumberFormatException();
        for (int i=0; i<args.length; i++) {
            int a = args.length == 3 ? i : axis;
            result[a] = evaluate(args[i],current[a]);
            if (a == 1 ? result[a]<0 || result[a]>ceiling : result[a]<-30000000 || result[a]>=30000000)
                throw new NumberFormatException();
        }
        return result;
    }

    static int evaluate(String source, int origin) {
        String s = source.trim();
        if (s.length()>96 || s.matches(".*[0-9]\\s+[0-9].*")) throw new NumberFormatException();
        CoordinateInput parser = new CoordinateInput(s.replaceAll("\\s+",""));
        boolean relative = parser.take('~');
        long n = relative && parser.at == parser.text.length() ? 0 : parser.sum();
        if (parser.at != parser.text.length()) throw new NumberFormatException();
        return Math.toIntExact(Math.addExact(n,relative ? origin : 0));
    }

    private boolean take(char ch) {
        if (at >= text.length() || text.charAt(at) != ch) return false;
        at++;
        return true;
    }

    private long sum() {
        long value=product();
        while (true) {
            if (take('+')) value=Math.addExact(value,product());
            else if (take('-')) value=Math.subtractExact(value,product());
            else return value;
        }
    }

    private long product() {
        long value=number();
        while (true) {
            if (take('*')) value=Math.multiplyExact(value,number());
            else if (take('/')) {
                long divisor=number();
                if (divisor==0 || value%divisor!=0 || value==Long.MIN_VALUE && divisor==-1)
                    throw new NumberFormatException();
                value/=divisor;
            } else return value;
        }
    }

    private long number() {
        boolean negative=take('-');
        if (!negative) take('+');
        long n;
        if (take('(')) {
            n=sum();
            if (!take(')')) throw new NumberFormatException();
        } else {
            int start=at;
            while (at<text.length() && Character.isDigit(text.charAt(at))) at++;
            if (start==at) throw new NumberFormatException();
            n=Long.parseLong(text.substring(start,at));
        }
        return negative ? Math.negateExact(n) : n;
    }
}
