const EXAMPLES = {
  "Merge sort": `void sort(int[] a, int lo, int hi) {
    if (lo >= hi) return;
    int mid = (lo + hi) / 2;
    sort(a, lo, mid);
    sort(a, mid + 1, hi);
    merge(a, lo, mid, hi);
}

void merge(int[] a, int lo, int mid, int hi) {
    int[] tmp = new int[hi - lo + 1];
    int i = lo, j = mid + 1, k = 0;
    while (i <= mid && j <= hi) {
        tmp[k++] = a[i] <= a[j] ? a[i++] : a[j++];
    }
    while (i <= mid) tmp[k++] = a[i++];
    while (j <= hi) tmp[k++] = a[j++];
    for (int t = 0; t < tmp.length; t++) a[lo + t] = tmp[t];
}`,
  "Binary search": `int search(int[] a, int target) {
    int lo = 0, hi = a.length - 1;
    while (lo <= hi) {
        int mid = lo + (hi - lo) / 2;
        if (a[mid] == target) return mid;
        if (a[mid] < target) lo = mid + 1;
        else hi = mid - 1;
    }
    return -1;
}`,
  "Naive fibonacci": `long fib(int n) {
    if (n <= 1) return n;
    return fib(n - 1) + fib(n - 2);
}`,
  "Memoised fibonacci": `long fib(int n, long[] memo) {
    if (n <= 1) return n;
    if (memo[n] != 0) return memo[n];
    memo[n] = fib(n - 1, memo) + fib(n - 2, memo);
    return memo[n];
}`,
  "Two sum (hash map)": `int[] twoSum(int[] nums, int target) {
    Map<Integer, Integer> seen = new HashMap<>();
    for (int i = 0; i < nums.length; i++) {
        int need = target - nums[i];
        if (seen.containsKey(need)) {
            return new int[] { seen.get(need), i };
        }
        seen.put(nums[i], i);
    }
    return new int[0];
}`,
  "Knapsack DP": `int knapsack(int[] wt, int[] val, int cap) {
    int n = wt.length;
    int[][] dp = new int[n + 1][cap + 1];
    for (int i = 1; i <= n; i++) {
        for (int w = 0; w <= cap; w++) {
            if (wt[i - 1] <= w) {
                dp[i][w] = Math.max(dp[i - 1][w], val[i - 1] + dp[i - 1][w - wt[i - 1]]);
            } else {
                dp[i][w] = dp[i - 1][w];
            }
        }
    }
    return dp[n][cap];
}`,
  "Bubble sort": `void bubbleSort(int[] a) {
    for (int i = 0; i < a.length; i++) {
        for (int j = 0; j < a.length - i - 1; j++) {
            if (a[j] > a[j + 1]) {
                int t = a[j];
                a[j] = a[j + 1];
                a[j + 1] = t;
            }
        }
    }
}`,
  "String concat in a loop": `String joinAll(String[] parts) {
    String s = "";
    for (int i = 0; i < parts.length; i++) {
        s += parts[i];
    }
    return s;
}`
};

const codeEl = document.getElementById("code");
const resultEl = document.getElementById("result");
const button = document.getElementById("analyze");
const select = document.getElementById("examples");

for (const name of Object.keys(EXAMPLES)) {
  const opt = document.createElement("option");
  opt.value = name;
  opt.textContent = name;
  select.appendChild(opt);
}
select.addEventListener("change", () => {
  if (EXAMPLES[select.value]) {
    codeEl.value = EXAMPLES[select.value];
    analyze();
  }
  select.value = "";
});

codeEl.addEventListener("keydown", (e) => {
  if (e.key === "Tab") {
    e.preventDefault();
    const { selectionStart: s, selectionEnd: end, value } = codeEl;
    codeEl.value = value.slice(0, s) + "    " + value.slice(end);
    codeEl.selectionStart = codeEl.selectionEnd = s + 4;
  }
  if ((e.metaKey || e.ctrlKey) && e.key === "Enter") analyze();
});
button.addEventListener("click", analyze);

function esc(text) {
  return String(text).replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
  }[c]));
}

async function analyze() {
  const code = codeEl.value.trim();
  if (!code) {
    resultEl.innerHTML = '<p class="error">Paste some Java code first.</p>';
    return;
  }
  button.disabled = true;
  button.textContent = "Analyzing";
  try {
    const res = await fetch("/api/analyze", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ code })
    });
    const data = await res.json();
    if (!res.ok) {
      resultEl.innerHTML = '<p class="error">' + esc(data.error || "Something went wrong.") + "</p>";
      return;
    }
    render(data);
  } catch (e) {
    resultEl.innerHTML = '<p class="error">Could not reach the server. Try again.</p>';
  } finally {
    button.disabled = false;
    button.textContent = "Analyze";
  }
}

function render(data) {
  let html = "";
  html += '<div class="big">'
    + '<div><div class="label">Time</div><div class="value">' + esc(data.time) + "</div></div>"
    + '<div><div class="label">Space</div><div class="value">' + esc(data.space) + "</div></div>"
    + "</div>";
  html += '<div class="confidence">Confidence: ' + esc(data.confidence) + "</div>";

  const recursive = data.methods.filter((m) => m.recurrence);
  if (recursive.length) {
    html += "<h2>Recurrence</h2>";
    for (const m of recursive) {
      html += '<p class="recurrence">' + esc(m.name) + "(): " + esc(m.recurrence) + "</p>";
    }
  }

  if (data.evidence.length) {
    html += "<h2>Why</h2><ul>";
    for (const line of data.evidence) html += "<li>" + esc(line) + "</li>";
    html += "</ul>";
  }

  if (data.methods.length > 1) {
    html += "<h2>Per method</h2><table><tr><th>Method</th><th>Time</th><th>Space</th></tr>";
    for (const m of data.methods) {
      html += "<tr><td class='mono'>" + esc(m.name) + "()</td><td class='mono'>"
        + esc(m.time) + "</td><td class='mono'>" + esc(m.space) + "</td></tr>";
    }
    html += "</table>";
  }

  if (data.warnings.length) {
    html += "<h2>Assumptions</h2><ul>";
    for (const w of data.warnings) html += "<li>" + esc(w) + "</li>";
    html += "</ul>";
  }

  resultEl.innerHTML = html;
}

codeEl.value = EXAMPLES["Merge sort"];
analyze();
