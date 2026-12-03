// node_modules/.pnpm/preact@11.2.0/node_modules/preact/dist/preact.mjs
var e, t, n, r, i, a, o, s, c, l, u = Symbol.for("pv"), d = {}, f = [], p = /^m(i|n|o|s|text|space)$/, m = Array.isArray, h = f.slice, g = Object.assign;
function _(e) {
	e && e.parentNode && e.remove();
}
function v(e, t, n) {
	var r, i, a, o = {}, s = arguments.length;
	for (a in t) a == "key" ? r = t[a] : a == "ref" && typeof e != "function" ? i = t[a] : o[a] = t[a];
	return s > 2 && (o.children = s > 3 ? h.call(arguments, 2) : n), y(e, o, r, i, null);
}
function y(n, r, i, a, o) {
	var s = {
		type: n,
		props: r,
		key: i,
		ref: a,
		__k: null,
		__: null,
		__b: 0,
		__e: null,
		__c: null,
		constructor: u,
		__v: o || ++t,
		__i: -1,
		__u: 0
	};
	return !o && e.vnode && e.vnode(s), s;
}
function b(e) {
	return e.children;
}
function x(e, t) {
	this.props = e, this.context = t, this.__g = 0;
}
function S(e, t) {
	if (t == null) return e.__ && S(e.__, e.__i + 1);
	for (var n; t < e.__k.length; t++) if ((n = e.__k[t]) && n.__e) return n.__e;
	return typeof e.type != "function" || e.props.__P ? null : S(e);
}
function C(t) {
	var n, r = t.__v, i = r.__e, a = [], o = [], s = t.__P;
	s && ((n = g({ constructor: u }, r)).__v = r.__v + 1, e.vnode && e.vnode(n), P(s, n, r, t.__n, s.namespaceURI, 32 & r.__u ? [i] : null, a, i || S(r), 32 & r.__u, o), n.__v = r.__v, n.__.__k[n.__i] = n, te(a, n, o), r.__ = r.__e = null, n.__e != i && w(n));
}
function w(e) {
	if ((e = e.__) && e.__c && !e.props.__P) return e.__e = null, e.__k.some(function(t) {
		return t && (e.__e = t.__e);
	}), w(e);
}
function T(t) {
	(8 & t.__g || (t.__g |= 8, n.push(t), i++)) && r == e.debounceRendering || ((r = e.debounceRendering) || queueMicrotask)(E);
}
function E() {
	try {
		for (var e, t = 1; n.length;) n.length > t && n.sort(a), e = n.shift(), t = n.length, 8 & e.__g && C(e);
	} finally {
		(i = n.length) && (r || queueMicrotask)(E);
	}
}
function D(e, t, n, r, i, a, o, s, c, l, u) {
	var p, m, h, g, _, v, y = r.__k || f, b = t.length;
	for (c = O(n, t, y, c, b), p = 0; p < b; p++) (h = n.__k[p]) != null && (m = ~h.__i && y[h.__i] || d, h.__i = p, v = P(e, h, m, i, a, o, s, c, l, u), g = h.__e, (m.ref != h.ref || 8 & m.__u) && (m.ref && I(m.ref, null, h, m), h.ref && u.push(h.ref, h.__c || g, h)), _ = _ || g, 4 & h.__u ? (c = k(h, c, e, !m.__v), m.__e && (m.__e = null)) : typeof h.type == "function" && v !== void 0 ? c = v : g && (c = g.nextSibling), h.__u &= -21);
	return n.__e = _, c;
}
function O(e, t, n, r, i) {
	var a, o, s, c, l, d, f, p, h, g = n.length, _ = g, v = 0, x = 0, C = e.__k = Array(i);
	for (a = 0; a < i; a++) (o = t[a]) != null && typeof o != "boolean" && typeof o != "function" ? (typeof o != "object" || o.constructor === String ? o = C[a] = y(null, o) : m(o) ? o = C[a] = y(b, { children: o }) : o.constructor === u && o.__b ? o = C[a] = y(o.type, o.props, o.key, o.ref, o.__v) : C[a] = o, c = a + v, o.__ = e, o.__b = e.__b + 1, s = null, ~(l = o.__i = A(o, n, c, _)) && (_--, (s = n[l]) && (s.__u |= 2)), s && s.__v ? (o.__u |= 16, l == c - 1 ? v-- : l == c + 1 ? v++ : l != c && (l > c ? v-- : v++, x = 1)) : (~l || (i > g ? v-- : i < g && v++), typeof o.type != "function" && (o.__u |= 4))) : C[a] = null;
	if (x) {
		for (d = [], f = [], a = 0; a < i; a++) if ((o = C[a]) && 16 & o.__u) {
			for (v = 0, p = d.length; v < p;) d[h = v + p >> 1] < o.__i ? v = h + 1 : p = h;
			d[v] = o.__i, f[a] = v + 1;
		}
		for (v = d.length; a--;) f[a] && (f[a] == v ? v-- : C[a].__u |= 4);
	}
	if (_) for (a = 0; a < g; a++) !(s = n[a]) || 2 & s.__u || (s.__e == r && (r = S(s)), L(s, s));
	return r;
}
function k(e, t, n, r) {
	var i, a, o, s;
	if (typeof e.type == "function") {
		if (e.props.__P) return t;
		if (i = e.__k) for (a = 0; a < i.length; a++) i[a] && (i[a].__ = e, t = k(i[a], t, n, !1));
		return t;
	}
	for (t && !t.parentNode && (t = S(e)) && !t.parentNode && (t = null), o = e.__e, s = t; s && s.nodeType == 8;) s = s.nextSibling;
	for (o != s && (!r && n.moveBefore && o.parentNode ? n.moveBefore(o, t) : n.insertBefore(o, t || null)), t = o; (t = t && t.nextSibling) && t.nodeType == 8 && !t.data.startsWith("$s"););
	return t;
}
function A(e, t, n, r) {
	var i, a = e.key, o = e.type, s = t[n], c = s && !(2 & s.__u);
	if (s === null && a == null || c && a == s.key && o == s.type) return n;
	if (r > +!!c) {
		for (i = n - 1; i >= 0; i--) if ((s = t[i]) && !(2 & s.__u) && a == s.key && o == s.type) return i;
		for (i = n + 1; i < t.length; i++) if ((s = t[i]) && !(2 & s.__u) && a == s.key && o == s.type) return i;
	}
	return -1;
}
function j(e, t, n) {
	n == null && (n = ""), t[0] == "-" ? e.setProperty(t, n) : e[t] = n;
}
function M(e, t, n, r, i) {
	var a, o;
	if (t == "style") {
		if (typeof n == "string") e.style.cssText = n;
		else {
			if (typeof r == "string" && (e.style.cssText = r = ""), r) for (t in r) n && t in n || j(e.style, t);
			if (n) for (t in n) r && n[t] == r[t] || j(e.style, t, n[t]);
		}
	} else if (t[0] == "o" && t[1] == "n") typeof n != "function" && (n = null), typeof r != "function" && (r = null), (e.__e || (e.__e = {}))[t] = n, n && r || (o = l[t] || (l[t] = N(t)), (e.__a || (e.__a = {}))[t] = c, a = t != (t = t.replace(s, "$1")), (t = t.slice(2))[0] < "a" && (t = t.toLowerCase()), n ? e.addEventListener(t, o, a) : e.removeEventListener(t, o, a));
	else {
		if (i == "http://www.w3.org/2000/svg") t = t.replace(/xlink(H|:h)/, "h").replace(/sName$/, "s");
		else if (t != "width" && t != "height" && t != "href" && t != "list" && t != "form" && t != "tabIndex" && t != "download" && t != "rowSpan" && t != "colSpan" && t != "role" && t != "popover" && t in e) try {
			e[t] = n == null ? "" : n;
			return;
		} catch {}
		if (typeof n == "function") return;
		n == null || !1 === n && t[4] != "-" ? e.removeAttribute(t) : e.setAttribute(t, t == "popover" && n == 1 ? "" : n);
	}
}
function N(t) {
	return function(n) {
		var r = this.__e;
		if (r) {
			if (r = r[t], n[o] == null) n[o] = c++;
			else if (n[o] < this.__a[t]) return;
			return r(e.event ? e.event(n) : n);
		}
	};
}
function P(t, n, r, i, a, o, s, c, l, d) {
	var p, h, v, y, C, w, T, E, O, k, A, j, M, N, P, te, I, R, z = n.type;
	if (n.constructor !== u) return null;
	128 & r.__u && (l = 32 & r.__u, p = r.__c.__z) && (n.__u |= l, h = o = [], p.nodeType == 8 ? c = F(p, o) : o.push(p), c = o[0] || c), (p = e.__b) && p(n);
	n: if (typeof z == "function") {
		v = s.length;
		try {
			if (E = n.props, O = (p = z.prototype) && p.render, k = (p = z.contextType) && i[p.__c], A = p ? k ? k.props.value : p.__ : i, (y = r.__c) ? (n.__c = y, 2 & y.__g && (y.__g |= 1)) : (O ? n.__c = y = new z(E, A) : (n.__c = y = new x(E, A), y.constructor = z, y.render = re), k && k.sub(y), y.state || (y.state = {}), y.__n = i, y.__g |= 8, y.__h = [], y.__k = []), O && (y.__s || (y.__s = y.state), z.getDerivedStateFromProps && (y.__s == y.state && (y.__s = g({}, y.__s)), g(y.__s, z.getDerivedStateFromProps(E, y.__s)))), C = y.props, w = y.state, y.__v = n, r.__c) {
				if (E !== C && O && !z.getDerivedStateFromProps && y.componentWillReceiveProps && y.componentWillReceiveProps(E, A), n.__v == r.__v && !(8 & y.__g) || !(4 & y.__g) && y.shouldComponentUpdate && !1 === y.shouldComponentUpdate(E, y.__s, A)) {
					n.__v != r.__v && (y.props = E, y.state = y.__s, y.__g &= -9), n.__e = r.__e, n.__k = r.__k, n.__k.some(function(e) {
						e && (e.__ = n);
					}), f.push.apply(y.__h, y.__k), y.__k = [], y.__h.length && s.push(y), c = S(r);
					break n;
				}
				y.componentWillUpdate && y.componentWillUpdate(E, y.__s, A), O && y.componentDidUpdate && y.__h.push(function() {
					y.componentDidUpdate(C, w, T);
				});
			} else O && !z.getDerivedStateFromProps && y.componentWillMount && y.componentWillMount(), O && y.componentDidMount && y.__h.push(y.componentDidMount);
			y.context = A, y.props = E, y.__P = t, y.__g &= -5, j = e.__r, M = O ? 25 : 0;
			do
				y.__g &= -9, j && j(n), p = y.render(y.props, y.state = y.__s, y.context);
			while (8 & y.__g && ++M < 25);
			O && (f.push.apply(y.__h, y.__k), y.__k = []), y.state = y.__s, y.getChildContext && (i = g({}, i, y.getChildContext())), O && r.__c && y.getSnapshotBeforeUpdate && (T = y.getSnapshotBeforeUpdate(C, w)), N = p && p.type === b && p.key == null ? p.props.children : p, E.__P && (p = c, a = (t = E.__P).namespaceURI, l = o = null, r.props && r.props.__P != t && (r.__k.some(function(e) {
				e && L(e, e);
			}), r.__k = null), c = r.__k ? S(r, 0) : null), c = D(t, m(N) ? N : [N], n, r, i, a, o, s, c, l, d), E.__P && (n.__e = null, c = p), n.__u &= -161, h && h.some(_), y.__h.length && s.push(y), 1 & y.__g && (y.__g &= -4);
		} catch (t) {
			if (s.length = v, n.__v = null, l || o) {
				if (t && t.then) {
					if (n.__u |= 128 | l, o) {
						for (~(I = o.indexOf(c || void 0)) || (I = o.length); (R = o[I - 1]) && R.nodeType == 8;) I--;
						for (; I < o.length; I++) if (R = o[I]) {
							if (o[I] = null, P) {
								if (R == te) break;
							} else {
								if (R.nodeType != 8) break;
								R.data.startsWith("$s") && (te = F(P = R));
							}
						}
					}
					if (!P) {
						for (; c && c.nodeType == 8 && c.nextSibling;) c = c.nextSibling;
						P = c;
					}
					(p = F(P = n.__c.__z || (n.__c.__z = P))) ? (n.__e = P, c = p) : n.__e = c, c = c && c.nextSibling;
				} else o && o.some(_);
			} else n.__e = r.__e;
			n.__k || (n.__k = r.__k || []), t && t.then || ee(n), e.__e(t, n, r);
		}
	} else c = n.__e = ne(r.__e, n, r, i, a, o, s, l, d, t);
	return (p = e.diffed) && p(n), c;
}
function F(e, t) {
	if (e && e.nodeType == 8 && e.data.startsWith("$s")) for (var n = 1; e = e.nextSibling;) {
		if (e.nodeType == 8) {
			if (e.data.startsWith("$s")) n++;
			else if (e.data.startsWith("/$s") && !--n) return e;
		}
		t && t.push(e);
	}
}
function ee(e) {
	e && (e.__c && (e.__c.__g |= 4), e.__k && e.__k.some(ee));
}
function te(t, n, r) {
	for (var i = 0; i < r.length;) I(r[i++], r[i++], r[i++]);
	e.__c && e.__c(n, t), t.some(function(n) {
		try {
			t = n.__h, n.__h = [], t.some(function(e) {
				e.call(n);
			});
		} catch (t) {
			e.__e(t, n.__v);
		}
	});
}
function ne(t, n, r, i, a, o, s, c, l, u) {
	var f, g, v, y, b, x, C, w, T = r.props || d, E = n.props, O = n.type;
	if (O == "svg" ? a = "http://www.w3.org/2000/svg" : O == "math" ? a = "http://www.w3.org/1998/Math/MathML" : a || (a = "http://www.w3.org/1999/xhtml"), o) {
		for (f = 0; f < o.length; f++) if ((b = o[f]) && (O ? b.localName == O : b.nodeType == 3)) {
			t = b, o[f] = null;
			break;
		}
	}
	if (!t) {
		if (w = u.ownerDocument || document, !O) return w.createTextNode(E);
		t = w.createElementNS(a, O, E.is ? E : u), c && (e.__m && e.__m(n, o), c = !1), o = null;
	}
	if (O) {
		if (u = O == "template" && t.content || t, o = O == "textarea" && E.defaultValue != null ? null : o && h.call(u.childNodes), !c && o) for (T = {}, f = 0; f < t.attributes.length; f++) T[(b = t.attributes[f]).name] = b.value;
		for (f in T) b = T[f], f == "dangerouslySetInnerHTML" ? v = b : f == "children" || f in E || f == "value" && "defaultValue" in E || f == "checked" && "defaultChecked" in E || M(t, f, null, b, a);
		for (f in E) b = E[f], f == "children" ? y = b : f == "dangerouslySetInnerHTML" ? g = b : f == "value" ? x = b : f == "checked" ? C = b : c && typeof b != "function" || T[f] === b || M(t, f, b, T[f], a);
		g ? (c || v && (g.__html == v.__html || g.__html == t.innerHTML) || (t.innerHTML = g.__html), n.__k = []) : (v && (t.textContent = ""), (O == "foreignObject" || a == "http://www.w3.org/1998/Math/MathML" && p.test(O)) && (a = "http://www.w3.org/1999/xhtml"), D(u, m(y) ? y : [y], n, r, i, a, o, s, o ? o[0] : r.__k && S(r, 0), c, l), o && o.some(_)), c && O != "textarea" || (f = "value", O == "progress" && x == null ? t.removeAttribute(f) : x == null || x === t[f] && (O != "progress" || x) || M(t, f, x, T[f], a), f = "checked", C != null && C != t[f] && M(t, f, C, T[f], a));
	} else T === E || c && t.data == E || (t.data = E);
	return t;
}
function I(t, n, r, i) {
	try {
		typeof t == "function" ? n ? n.__x = t(n) || 1 : i && (i = i.__c || i.__e) && (n = i.__x) && (i.__x = null, typeof n == "function" ? n() : t(null)) : t.current = n;
	} catch (t) {
		e.__e(t, r);
	}
}
function L(t, n, r) {
	var i, a, o, s;
	if (e.unmount && e.unmount(t), !(i = t.ref) || i.current && i.current != t.__e || I(i, null, n, t), i = t.__c) {
		if (i.componentWillUnmount) try {
			i.componentWillUnmount();
		} catch (t) {
			e.__e(t, n);
		}
		i.__P = i.__n = null;
	}
	if (i = t.__k) for (s = 0; s < i.length; s++) i[s] && L(i[s], n, typeof t.type != "function" || r && !t.props.__P);
	!r && (i = t.__c) && (i = i.__z) && (a = F(i, o = [])) && (i == t.__e && o.some(_), _(a), _(i)), r || _(t.__e), t.__e = t.__c = t.__ = null;
}
function re(e, t, n) {
	return this.constructor(e, n);
}
function R(t, n) {
	var r, i, a, o;
	e.__ && e.__(t, n), n.nodeType == 9 && (n = n.documentElement), i = (r = t && 32 & t.__u) ? null : n.__k, n.__k = y(b, { children: [t] }), a = [], o = [], P(n, n.__k, i || d, d, n.namespaceURI, i ? null : n.firstChild ? h.call(n.childNodes) : null, a, i ? i.__e : n.firstChild, r, o), te(a, n.__k, o), n.__k.props.children = null;
}
e = { __e: function(e, t, n, r) {
	for (var a, o, s; t = t.__;) if ((a = t.__c) && !(1 & a.__g)) {
		a.__g |= 4;
		try {
			if ((s = (o = a.constructor) && o.getDerivedStateFromError) && a.setState(o.getDerivedStateFromError(e)), a.componentDidCatch && (a.componentDidCatch(e, r || {}), s = 1), s && 8 & a.__g) return void (a.__g |= 2);
		} catch (t) {
			e = t;
		}
	}
	throw i = 0, e;
} }, t = 0, x.prototype.setState = function(e, t) {
	var n = this.__s;
	n && n != this.state || (n = this.__s = g({}, this.state)), typeof e == "function" && (e = e(g({}, n), this.props)), e && (g(n, e), this.__v && (t && this.__k.push(t), T(this)));
}, x.prototype.forceUpdate = function(e) {
	this.__v && (this.__g |= 4, e && this.__h.push(e), T(this));
}, x.prototype.render = b, n = [], i = 0, a = function(e, t) {
	return e.__v.__b - t.__v.__b;
}, o = Symbol(), s = /(PointerCapture)$|Capture$/i, c = 0, l = {};
// src/lib/botlook.ts
var z = [
	"blob",
	"circle",
	"rounded",
	"squircle",
	"hexagon",
	"cloud"
], ie = [
	"dots",
	"ovals",
	"pills",
	"happy",
	"sleepy",
	"sparkle",
	"wink",
	"glasses",
	"star"
], ae = [
	"none",
	"smile",
	"grin",
	"open",
	"cat",
	"flat",
	"tongue",
	"smirk",
	"tiny"
], oe = [
	"none",
	"antenna",
	"headphones",
	"bow",
	"cap",
	"halo",
	"sprout",
	"crown"
], se = [
	"none",
	"soft",
	"ring"
], ce = [
	"built",
	"emoji",
	"image"
], le = {
	kind: "built",
	shape: "blob",
	fill: {
		type: "gradient",
		color: "#c9bcff",
		to: "#4a2bc4"
	},
	eyes: "pills",
	mouth: "none",
	accessory: "none",
	accent: "#f59e0b",
	blush: !1,
	background: "none",
	emoji: ""
}, B = {
	circle: "M32 7C45.81 7 57 18.19 57 32C57 45.81 45.81 57 32 57C18.19 57 7 45.81 7 32C7 18.19 18.19 7 32 7Z",
	rounded: "M21 7L43 7C50.73 7 57 13.27 57 21L57 43C57 50.73 50.73 57 43 57L21 57C13.27 57 7 50.73 7 43L7 21C7 13.27 13.27 7 21 7Z",
	squircle: "M32 7C51 7 57 13 57 32C57 51 51 57 32 57C13 57 7 51 7 32C7 13 13 7 32 7Z",
	hexagon: "M26.37 8.75Q32 5.5 37.63 8.75L49.75 15.75Q55.38 19 55.38 25.5L55.38 39.5Q55.38 46 49.75 49.25L37.63 56.25Q32 59.5 26.37 56.25L14.25 49.25Q8.62 46 8.62 39.5L8.62 25.5Q8.62 19 14.25 15.75Z",
	cloud: "M19.5 23.5C26.4 23.5 32 29.1 32 36C32 42.9 26.4 48.5 19.5 48.5C12.6 48.5 7 42.9 7 36C7 29.1 12.6 23.5 19.5 23.5ZM32 8.5C40.56 8.5 47.5 15.44 47.5 24C47.5 32.56 40.56 39.5 32 39.5C23.44 39.5 16.5 32.56 16.5 24C16.5 15.44 23.44 8.5 32 8.5ZM45 20.5C51.9 20.5 57.5 26.1 57.5 33C57.5 39.9 51.9 45.5 45 45.5C38.1 45.5 32.5 39.9 32.5 33C32.5 26.1 38.1 20.5 45 20.5ZM19.5 32L44.5 32C51.4 32 57 37.6 57 44.5L57 44.5C57 51.4 51.4 57 44.5 57L19.5 57C12.6 57 7 51.4 7 44.5L7 44.5C7 37.6 12.6 32 19.5 32Z",
	blob: "M32 7C46.06 7 56.74 16.9 56.74 30.7C56.74 45.28 46.06 57 31.74 57C17.94 57 7.26 45.8 7.26 31.48C7.26 17.42 17.94 7 32 7Z",
	shine_default: "M20.5 14.12C23.83 12.64 27.2 12.95 28.03 14.82C28.86 16.68 26.83 19.4 23.5 20.88C20.17 22.36 16.8 22.05 15.97 20.18C15.14 18.32 17.17 15.6 20.5 14.12Z",
	shine_cloud: "M24.87 12.4C27.99 11.27 31.01 11.74 31.64 13.45C32.26 15.16 30.24 17.47 27.13 18.6C24.01 19.73 20.99 19.26 20.36 17.55C19.74 15.84 21.76 13.53 24.87 12.4Z",
	shine_hex: "M21.45 15.59C24.38 14.03 27.44 14.07 28.3 15.68C29.15 17.29 27.48 19.86 24.55 21.41C21.62 22.97 18.56 22.93 17.7 21.32C16.85 19.71 18.52 17.14 21.45 15.59Z",
	eye_dots: "M24 26.6C25.88 26.6 27.4 28.12 27.4 30C27.4 31.88 25.88 33.4 24 33.4C22.12 33.4 20.6 31.88 20.6 30C20.6 28.12 22.12 26.6 24 26.6ZM40 26.6C41.88 26.6 43.4 28.12 43.4 30C43.4 31.88 41.88 33.4 40 33.4C38.12 33.4 36.6 31.88 36.6 30C36.6 28.12 38.12 26.6 40 26.6Z",
	eye_dots_hi: "M25.15 27.6C25.76 27.6 26.25 28.09 26.25 28.7C26.25 29.31 25.76 29.8 25.15 29.8C24.54 29.8 24.05 29.31 24.05 28.7C24.05 28.09 24.54 27.6 25.15 27.6ZM41.15 27.6C41.76 27.6 42.25 28.09 42.25 28.7C42.25 29.31 41.76 29.8 41.15 29.8C40.54 29.8 40.05 29.31 40.05 28.7C40.05 28.09 40.54 27.6 41.15 27.6Z",
	eye_ovals: "M24 25.9C25.49 25.9 26.7 27.74 26.7 30C26.7 32.26 25.49 34.1 24 34.1C22.51 34.1 21.3 32.26 21.3 30C21.3 27.74 22.51 25.9 24 25.9ZM40 25.9C41.49 25.9 42.7 27.74 42.7 30C42.7 32.26 41.49 34.1 40 34.1C38.51 34.1 37.3 32.26 37.3 30C37.3 27.74 38.51 25.9 40 25.9Z",
	eye_ovals_hi: "M24.9 27.2C25.45 27.2 25.9 27.65 25.9 28.2C25.9 28.75 25.45 29.2 24.9 29.2C24.35 29.2 23.9 28.75 23.9 28.2C23.9 27.65 24.35 27.2 24.9 27.2ZM40.9 27.2C41.45 27.2 41.9 27.65 41.9 28.2C41.9 28.75 41.45 29.2 40.9 29.2C40.35 29.2 39.9 28.75 39.9 28.2C39.9 27.65 40.35 27.2 40.9 27.2Z",
	eye_pills: "M26.6 28.35L26.6 28.35C27.82 28.35 28.8 29.33 28.8 30.55L28.8 33.45C28.8 34.67 27.82 35.65 26.6 35.65L26.6 35.65C25.38 35.65 24.4 34.67 24.4 33.45L24.4 30.55C24.4 29.33 25.38 28.35 26.6 28.35ZM37.4 28.35L37.4 28.35C38.62 28.35 39.6 29.33 39.6 30.55L39.6 33.45C39.6 34.67 38.62 35.65 37.4 35.65L37.4 35.65C36.18 35.65 35.2 34.67 35.2 33.45L35.2 30.55C35.2 29.33 36.18 28.35 37.4 28.35Z",
	eye_happy: "M18.8 31.6Q24 23.4 29.2 31.6Q29.6 32.6 28.6 32.9Q27.6 33.1 27.1 32.2Q24 27.4 20.9 32.2Q20.4 33.1 19.4 32.9Q18.4 32.6 18.8 31.6ZM34.8 31.6Q40 23.4 45.2 31.6Q45.6 32.6 44.6 32.9Q43.6 33.1 43.1 32.2Q40 27.4 36.9 32.2Q36.4 33.1 35.4 32.9Q34.4 32.6 34.8 31.6Z",
	eye_sleepy: "M18.8 28.4Q24 36.6 29.2 28.4Q29.6 27.4 28.6 27.1Q27.6 26.9 27.1 27.8Q24 32.6 20.9 27.8Q20.4 26.9 19.4 27.1Q18.4 27.4 18.8 28.4ZM34.8 28.4Q40 36.6 45.2 28.4Q45.6 27.4 44.6 27.1Q43.6 26.9 43.1 27.8Q40 32.6 36.9 27.8Q36.4 26.9 35.4 27.1Q34.4 27.4 34.8 28.4Z",
	eye_sparkle: "M24 24.6Q25.19 28.81 29.4 30Q25.19 31.19 24 35.4Q22.81 31.19 18.6 30Q22.81 28.81 24 24.6ZM40 24.6Q41.19 28.81 45.4 30Q41.19 31.19 40 35.4Q38.81 31.19 34.6 30Q38.81 28.81 40 24.6Z",
	eye_wink: "M24 26.6C25.88 26.6 27.4 28.12 27.4 30C27.4 31.88 25.88 33.4 24 33.4C22.12 33.4 20.6 31.88 20.6 30C20.6 28.12 22.12 26.6 24 26.6ZM34.8 31.6Q40 23.4 45.2 31.6Q45.6 32.6 44.6 32.9Q43.6 33.1 43.1 32.2Q40 27.4 36.9 32.2Q36.4 33.1 35.4 32.9Q34.4 32.6 34.8 31.6Z",
	eye_wink_hi: "M25.15 27.6C25.76 27.6 26.25 28.09 26.25 28.7C26.25 29.31 25.76 29.8 25.15 29.8C24.54 29.8 24.05 29.31 24.05 28.7C24.05 28.09 24.54 27.6 25.15 27.6Z",
	eye_glasses: "M24 23.2C27.76 23.2 30.8 26.24 30.8 30C30.8 33.76 27.76 36.8 24 36.8C20.24 36.8 17.2 33.76 17.2 30C17.2 26.24 20.24 23.2 24 23.2ZM24 24.9C21.18 24.9 18.9 27.18 18.9 30C18.9 32.82 21.18 35.1 24 35.1C26.82 35.1 29.1 32.82 29.1 30C29.1 27.18 26.82 24.9 24 24.9ZM40 23.2C43.76 23.2 46.8 26.24 46.8 30C46.8 33.76 43.76 36.8 40 36.8C36.24 36.8 33.2 33.76 33.2 30C33.2 26.24 36.24 23.2 40 23.2ZM40 24.9C37.18 24.9 34.9 27.18 34.9 30C34.9 32.82 37.18 35.1 40 35.1C42.82 35.1 45.1 32.82 45.1 30C45.1 27.18 42.82 24.9 40 24.9ZM31.5 28.6L32.5 28.6C33 28.6 33.4 29 33.4 29.5L33.4 29.5C33.4 30 33 30.4 32.5 30.4L31.5 30.4C31 30.4 30.6 30 30.6 29.5L30.6 29.5C30.6 29 31 28.6 31.5 28.6ZM24 28.2C25.22 28.2 26.2 29.18 26.2 30.4C26.2 31.62 25.22 32.6 24 32.6C22.78 32.6 21.8 31.62 21.8 30.4C21.8 29.18 22.78 28.2 24 28.2ZM40 28.2C41.22 28.2 42.2 29.18 42.2 30.4C42.2 31.62 41.22 32.6 40 32.6C38.78 32.6 37.8 31.62 37.8 30.4C37.8 29.18 38.78 28.2 40 28.2Z",
	eye_star: "M23.8 25.61Q24 25.1 24.2 25.61L25.04 27.79Q25.23 28.3 25.78 28.33L28.11 28.46Q28.66 28.49 28.23 28.83L26.42 30.3Q26 30.65 26.14 31.18L26.74 33.43Q26.88 33.96 26.42 33.67L24.46 32.4Q24 32.1 23.54 32.4L21.58 33.67Q21.12 33.96 21.26 33.43L21.86 31.18Q22 30.65 21.58 30.3L19.77 28.83Q19.34 28.49 19.89 28.46L22.22 28.33Q22.77 28.3 22.96 27.79ZM39.8 25.61Q40 25.1 40.2 25.61L41.04 27.79Q41.23 28.3 41.78 28.33L44.11 28.46Q44.66 28.49 44.23 28.83L42.42 30.3Q42 30.65 42.14 31.18L42.74 33.43Q42.88 33.96 42.42 33.67L40.46 32.4Q40 32.1 39.54 32.4L37.58 33.67Q37.12 33.96 37.26 33.43L37.86 31.18Q38 30.65 37.58 30.3L35.77 28.83Q35.34 28.49 35.89 28.46L38.22 28.33Q38.77 28.3 38.96 27.79Z",
	mouth_smile: "M25.8 39.4Q32 47.2 38.2 39.4Q38.6 38.8 38 38.4Q37.3 37.9 36.7 38.6Q32 44 27.3 38.6Q26.7 37.9 26 38.4Q25.4 38.8 25.8 39.4Z",
	mouth_grin: "M25.4 38.4L38.6 38.4C38.6 43.6 35.6 46.6 32 46.6C28.4 46.6 25.4 43.6 25.4 38.4Z",
	mouth_tongue: "M25.4 38.4L38.6 38.4C38.6 43.6 35.6 46.6 32 46.6C28.4 46.6 25.4 43.6 25.4 38.4Z",
	mouth_tongue_t: "M28.2 45.1C29 42.6 35 42.6 35.8 45.1C34.8 46.1 33.4 46.6 32 46.6C30.6 46.6 29.2 46.1 28.2 45.1Z",
	mouth_open: "M32 38.1C33.82 38.1 35.3 39.85 35.3 42C35.3 44.15 33.82 45.9 32 45.9C30.18 45.9 28.7 44.15 28.7 42C28.7 39.85 30.18 38.1 32 38.1Z",
	mouth_cat: "M25.6 39.6Q29 46 32 41.2Q35 46 38.4 39.6Q38.6 38.7 37.7 38.6Q37.1 38.6 36.9 39.2Q35 42.6 32.9 38.9Q32.5 38.3 32 38.3Q31.5 38.3 31.1 38.9Q29 42.6 27.1 39.2Q26.9 38.6 26.3 38.6Q25.4 38.7 25.6 39.6Z",
	mouth_flat: "M28.2 40L35.8 40C36.46 40 37 40.54 37 41.2L37 41.2C37 41.86 36.46 42.4 35.8 42.4L28.2 42.4C27.54 42.4 27 41.86 27 41.2L27 41.2C27 40.54 27.54 40 28.2 40Z",
	mouth_smirk: "M27 41.6Q33.6 44.6 38.6 38.4Q39 37.6 38.2 37.4Q37.6 37.3 37.2 37.9Q33.2 42.4 27.6 39.8Q26.9 39.6 26.6 40.3Q26.4 41.2 27 41.6Z",
	mouth_tiny: "M28.8 40.2Q32 44.4 35.2 40.2Q35.5 39.5 34.9 39.3Q34.4 39.1 34 39.6Q32 41.9 30 39.6Q29.6 39.1 29.1 39.3Q28.5 39.5 28.8 40.2Z",
	blush: "M18.6 35.3C20.64 35.3 22.3 36.33 22.3 37.6C22.3 38.87 20.64 39.9 18.6 39.9C16.56 39.9 14.9 38.87 14.9 37.6C14.9 36.33 16.56 35.3 18.6 35.3ZM45.4 35.3C47.44 35.3 49.1 36.33 49.1 37.6C49.1 38.87 47.44 39.9 45.4 39.9C43.36 39.9 41.7 38.87 41.7 37.6C41.7 36.33 43.36 35.3 45.4 35.3Z",
	acc_antenna_stick: "M32 -1.5L32 -1.5C32.55 -1.5 33 -1.05 33 -0.5L33 7C33 7.55 32.55 8 32 8L32 8C31.45 8 31 7.55 31 7L31 -0.5C31 -1.05 31.45 -1.5 32 -1.5Z",
	acc_antenna_ball: "M32 -6.4C33.88 -6.4 35.4 -4.88 35.4 -3C35.4 -1.12 33.88 0.4 32 0.4C30.12 0.4 28.6 -1.12 28.6 -3C28.6 -4.88 30.12 -6.4 32 -6.4Z",
	acc_antenna_hi: "M30.9 -5.15C31.48 -5.15 31.95 -4.68 31.95 -4.1C31.95 -3.52 31.48 -3.05 30.9 -3.05C30.32 -3.05 29.85 -3.52 29.85 -4.1C29.85 -4.68 30.32 -5.15 30.9 -5.15Z",
	acc_headphones_band: "M5 32C5 -7.5 59 -7.5 59 32L55.8 32C55.8 -3.2 8.2 -3.2 8.2 32Z",
	acc_headphones_cups: "M6 24L6.4 24C8.61 24 10.4 25.79 10.4 28L10.4 37C10.4 39.21 8.61 41 6.4 41L6 41C3.79 41 2 39.21 2 37L2 28C2 25.79 3.79 24 6 24ZM57.6 24L58 24C60.21 24 62 25.79 62 28L62 37C62 39.21 60.21 41 58 41L57.6 41C55.39 41 53.6 39.21 53.6 37L53.6 28C53.6 25.79 55.39 24 57.6 24Z",
	acc_bow: "M46 9.5C40.5 2.5 35.6 4.6 36.4 9.8C37 14 41 15 46 9.5ZM46 9.5C51.5 2.5 56.4 4.6 55.6 9.8C55 14 51 15 46 9.5Z",
	acc_bow_knot: "M46 6.8C47.49 6.8 48.7 8.01 48.7 9.5C48.7 10.99 47.49 12.2 46 12.2C44.51 12.2 43.3 10.99 43.3 9.5C43.3 8.01 44.51 6.8 46 6.8Z",
	acc_cap_dome: "M12.5 17.5C12.5 0.5 51.5 0.5 51.5 17.5Z",
	acc_cap_brim: "M10.5 17.5C10.5 13.6 53.5 13.6 53.5 17.5C53.5 22.4 10.5 22.4 10.5 17.5Z",
	acc_cap_button: "M32 2.3C33.05 2.3 33.9 3.15 33.9 4.2C33.9 5.25 33.05 6.1 32 6.1C30.95 6.1 30.1 5.25 30.1 4.2C30.1 3.15 30.95 2.3 32 2.3Z",
	acc_halo: "M32 -3.3C39.18 -3.3 45 -1.6 45 0.5C45 2.6 39.18 4.3 32 4.3C24.82 4.3 19 2.6 19 0.5C19 -1.6 24.82 -3.3 32 -3.3ZM32 -1.6C26.48 -1.6 22 -0.66 22 0.5C22 1.66 26.48 2.6 32 2.6C37.52 2.6 42 1.66 42 0.5C42 -0.66 37.52 -1.6 32 -1.6Z",
	acc_sprout_stem: "M31.3 8.5C31 4.5 31.6 1.4 32.7 -1L34 -0.4C33.1 1.8 32.8 4.8 33.1 8.5Z",
	acc_sprout_leaves: "M32.5 1.2C28.2 -4.4 22.4 -2.6 21.6 0.4C25.2 3.4 29.6 3.8 32.5 1.2ZM33.2 -0.4C36 -6.4 42.6 -6.6 43.8 -3.8C41 -0.4 36.6 0.8 33.2 -0.4Z",
	acc_crown: "M18.9 12Q18 12 18.11 11.11L19.39 0.39Q19.5 -0.5 20.15 0.13L25.15 4.97Q25.8 5.6 26.32 4.86L31.48 -2.46Q32 -3.2 32.52 -2.46L37.68 4.86Q38.2 5.6 38.85 4.97L43.85 0.13Q44.5 -0.5 44.61 0.39L45.89 11.11Q46 12 45.1 12Z",
	acc_crown_gems: "M32 4.4C32.99 4.4 33.8 5.21 33.8 6.2C33.8 7.19 32.99 8 32 8C31.01 8 30.2 7.19 30.2 6.2C30.2 5.21 31.01 4.4 32 4.4ZM24.6 6.9C25.32 6.9 25.9 7.48 25.9 8.2C25.9 8.92 25.32 9.5 24.6 9.5C23.88 9.5 23.3 8.92 23.3 8.2C23.3 7.48 23.88 6.9 24.6 6.9ZM39.4 6.9C40.12 6.9 40.7 7.48 40.7 8.2C40.7 8.92 40.12 9.5 39.4 9.5C38.68 9.5 38.1 8.92 38.1 8.2C38.1 7.48 38.68 6.9 39.4 6.9Z",
	bg_soft: "M32 0C49.67 0 64 14.33 64 32C64 49.67 49.67 64 32 64C14.33 64 0 49.67 0 32C0 14.33 14.33 0 32 0Z",
	bg_ring: "M32 0.4C49.45 0.4 63.6 14.55 63.6 32C63.6 49.45 49.45 63.6 32 63.6C14.55 63.6 0.4 49.45 0.4 32C0.4 14.55 14.55 0.4 32 0.4ZM32 2.2C15.54 2.2 2.2 15.54 2.2 32C2.2 48.46 15.54 61.8 32 61.8C48.46 61.8 61.8 48.46 61.8 32C61.8 15.54 48.46 2.2 32 2.2Z"
}, ue = "#ffffff", de = "#2a2838", fe = "#3f3a55", pe = "#f6b81a", me = "#2f9e5b", he = "#4cc27a", ge = "#ff7a9a", _e = "#ff7a93", ve = "Apple Color Emoji,Segoe UI Emoji,Noto Color Emoji,sans-serif", ye = {
	none: ["", "matrix(.9 0 0 .9 3.2 6.6)"],
	soft: ["matrix(.8 0 0 .8 6.4 6.4)", "matrix(.72 0 0 .72 8.96 11.68)"],
	ring: ["matrix(.78 0 0 .78 7.04 7.04)", "matrix(.702 0 0 .702 9.536 12.188)"]
}, be = /^#[0-9a-f]{6}$/, xe = (e) => {
	var t;
	return (t = B[e]) == null ? "" : t;
}, Se = (e) => typeof e == "string" && be.test(e.toLowerCase());
function Ce(e) {
	let t = parseInt(e.slice(1), 16);
	return [
		t >> 16 & 255,
		t >> 8 & 255,
		t & 255
	];
}
function we(e) {
	let [t, n, r] = Ce(e.color);
	if (e.type === "gradient") {
		let [i, a, o] = Ce(e.to);
		t = Math.floor((t + i) / 2), n = Math.floor((n + a) / 2), r = Math.floor((r + o) / 2);
	}
	return 299 * t + 587 * n + 114 * r >= 165e3 ? de : ue;
}
var V = (e, t, n) => `<path d="${e}"${t ? ` fill="${t}"` : ""}${n ? ` opacity="${n}"` : ""}/>`, Te = (e) => e.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
function Ee(e, t) {
	let n = e.eyes, r = V(xe(`eye_${n}`));
	return t === de && (n === "dots" || n === "ovals" || n === "wink") && (r += V(xe(`eye_${n}_hi`), "#fff")), `<g class="odb-eyes" fill="${t}">${r}</g>`;
}
function De(e, t) {
	if (e.mouth === "none") return "";
	let n = V(xe(`mouth_${e.mouth}`));
	return e.mouth === "tongue" && (n += V(B.mouth_tongue_t, _e)), `<g class="odb-mouth" fill="${t}">${n}</g>`;
}
function Oe(e) {
	let t = e.accent;
	switch (e.accessory) {
		case "antenna": return V(B.acc_antenna_stick, fe) + V(B.acc_antenna_ball, t) + V(B.acc_antenna_hi, "#fff", ".6");
		case "headphones": return V(B.acc_headphones_band, fe) + V(B.acc_headphones_cups, t);
		case "bow": return V(B.acc_bow, t) + V(B.acc_bow_knot, t) + V(B.acc_bow_knot, "#000", ".18");
		case "cap": return V(B.acc_cap_dome, t) + V(B.acc_cap_brim, t) + V(B.acc_cap_brim, "#000", ".18") + V(B.acc_cap_button, t);
		case "halo": return V(B.acc_halo, pe);
		case "sprout": return V(B.acc_sprout_stem, me) + V(B.acc_sprout_leaves, he);
		case "crown": return V(B.acc_crown, pe) + V(B.acc_crown_gems, t);
		default: return "";
	}
}
function ke(e) {
	let t = e.fill, n = t.color.toLowerCase(), r = t.to.toLowerCase(), i = t.type === "gradient" ? r : n, a = e.kind === "emoji" && e.emoji !== "", o = !a && e.accessory !== "none", [s, c] = ye[e.background], l = o ? c : s, u = "", d = n;
	if (t.type === "gradient") {
		let e = `odb-g-${n.slice(1)}-${r.slice(1)}`;
		u = `<defs><radialGradient id="${e}" gradientUnits="userSpaceOnUse" cx="22" cy="16" r="50"><stop offset="0" stop-color="${n}"/><stop offset="1" stop-color="${r}"/></radialGradient></defs>`, d = `url(#${e})`;
	}
	let f = "";
	e.background === "soft" ? f = V(B.bg_soft, i, ".16") : e.background === "ring" && (f = V(B.bg_ring, i));
	let p = `<path class="odb-body" d="${B[e.shape]}" fill="${d}"/>`;
	if (a) p += `<text x="32" y="33.5" text-anchor="middle" dominant-baseline="central" font-size="31" font-family="${ve}">${Te(e.emoji)}</text>`;
	else {
		let i = e.shape === "cloud" ? B.shine_cloud : e.shape === "hexagon" ? B.shine_hex : B.shine_default, a = we({
			type: t.type,
			color: n,
			to: r
		});
		p += V(i, "#fff", ".45"), e.blush && (p += V(B.blush, ge, ".5")), p += Ee(e, a) + De(e, a), o && (p += `<g class="odb-acc">${Oe(e)}</g>`);
	}
	let m = l ? `<g transform="${l}">${p}</g>` : p;
	return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64" class="odb">${u}${f}<g class="odb-bob">${m}</g></svg>`;
}
var Ae = ".odb{display:block;width:100%;height:100%;overflow:visible}\n.odb .odb-bob,.odb .odb-eyes{transform-box:fill-box;transform-origin:50% 60%}\n.odb-anim .odb-eyes{animation:odb-blink 5.6s ease-in-out infinite}\n[data-bot-state=thinking] .odb-bob{animation:odb-bob 1s ease-in-out infinite}\n[data-bot-state=happy] .odb-bob{animation:odb-hop .7s cubic-bezier(.34,1.56,.64,1)}\n@keyframes odb-blink{0%,45%,49%,100%{transform:scaleY(1)}47%{transform:scaleY(.1)}}\n@keyframes odb-bob{0%,100%{transform:translateY(0)}50%{transform:translateY(-7%)}}\n@keyframes odb-hop{0%,100%{transform:translateY(0) scale(1)}35%{transform:translateY(-12%) scale(1.06,.94)}70%{transform:translateY(0) scale(.97,1.03)}}\n@media (prefers-reduced-motion:reduce){.odb *{animation:none!important}}", je = (e, t) => typeof t == "string" && e.includes(t);
function Me(e) {
	if (typeof e != "string" || e === "") return !1;
	let t = Array.from(e);
	if (t.length > 10 || new TextEncoder().encode(e).length > 32) return !1;
	let n = !1;
	for (let e of t) {
		let t = e.codePointAt(0), r = t >= 126976 && t <= 129791 || t >= 9728 && t <= 10175 || t >= 8960 && t <= 9215 || t >= 11008 && t <= 11263 || t >= 8592 && t <= 8703 || t >= 9632 && t <= 9727 || t === 12336 || t === 12349 || t === 12951 || t === 12953 || t === 169 || t === 174 || t === 8252 || t === 8265 || t === 8482 || t === 8505 || t === 9410;
		if (!r && !(t === 8205 || t === 65039 || t === 8419 || t >= 917536 && t <= 917631 || t >= 48 && t <= 57 || t === 35 || t === 42)) return !1;
		n || (n = r || t === 8419);
	}
	return n;
}
function Ne(e) {
	let t = e && typeof e == "object" ? e : {}, n = t.fill && typeof t.fill == "object" ? t.fill : {}, r = le;
	return {
		kind: je(ce, t.kind) ? t.kind : r.kind,
		shape: je(z, t.shape) ? t.shape : r.shape,
		fill: {
			type: n.type === "solid" || n.type === "gradient" ? n.type : r.fill.type,
			color: Se(n.color) ? n.color.toLowerCase() : r.fill.color,
			to: Se(n.to) ? n.to.toLowerCase() : r.fill.to
		},
		eyes: je(ie, t.eyes) ? t.eyes : r.eyes,
		mouth: je(ae, t.mouth) ? t.mouth : r.mouth,
		accessory: je(oe, t.accessory) ? t.accessory : r.accessory,
		accent: Se(t.accent) ? t.accent.toLowerCase() : r.accent,
		blush: typeof t.blush == "boolean" ? t.blush : r.blush,
		background: je(se, t.background) ? t.background : r.background,
		emoji: Me(t.emoji) ? t.emoji : ""
	};
}
// widget/src/html.ts
var Pe = /* @__PURE__ */ new Set([
	"P",
	"BR",
	"A",
	"STRONG",
	"B",
	"EM",
	"I",
	"U",
	"S",
	"UL",
	"OL",
	"LI",
	"CODE",
	"PRE",
	"BLOCKQUOTE",
	"SPAN",
	"DIV",
	"H2",
	"H3",
	"HR"
]), Fe = /* @__PURE__ */ new Set([
	"SCRIPT",
	"STYLE",
	"IFRAME",
	"OBJECT",
	"EMBED",
	"TEMPLATE",
	"NOSCRIPT",
	"SVG",
	"MATH",
	"FORM",
	"INPUT",
	"BUTTON",
	"TEXTAREA",
	"SELECT",
	"LINK",
	"META",
	"IMG",
	"VIDEO",
	"AUDIO"
]);
function Ie(e, t) {
	var n;
	if (e.nodeType === 3) return t.createTextNode((n = e.textContent) == null ? "" : n);
	if (e.nodeType !== 1) return null;
	let r = e, i = r.tagName.toUpperCase();
	if (Fe.has(i)) return null;
	let a = Array.from(r.childNodes).map((e) => Ie(e, t)).filter((e) => e !== null);
	if (!Pe.has(i)) {
		let e = t.createDocumentFragment();
		return a.forEach((t) => e.appendChild(t)), e;
	}
	let o = t.createElement(i === "DIV" ? "p" : i.toLowerCase());
	if (i === "A") {
		var s;
		let e = (s = r.getAttribute("href")) == null ? "" : s;
		/^(https?:|mailto:)/i.test(e.trim()) && (o.setAttribute("href", e.trim()), o.setAttribute("target", "_blank"), o.setAttribute("rel", "noopener noreferrer nofollow"));
	}
	return a.forEach((e) => o.appendChild(e)), o;
}
function Le(e) {
	if (!e) return "";
	let t = new DOMParser().parseFromString(`<body>${e}</body>`, "text/html"), n = document.implementation.createHTMLDocument(""), r = n.createElement("div");
	return Array.from(t.body.childNodes).forEach((e) => {
		let t = Ie(e, n);
		t && r.appendChild(t);
	}), r.innerHTML;
}
function Re(e) {
	let t = /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(e.trim());
	if (!t) return "#ffffff";
	let n = t[1];
	n.length === 3 && (n = n.split("").map((e) => e + e).join(""));
	let [r, i, a] = [
		0,
		2,
		4
	].map((e) => parseInt(n.slice(e, e + 2), 16) / 255).map((e) => e <= .03928 ? e / 12.92 : ((e + .055) / 1.055) ** 2.4);
	return .2126 * r + .7152 * i + .0722 * a > .4 ? "#0a0a0a" : "#ffffff";
}
function ze(e) {
	return !!e && /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i.test(e.trim());
}
function Be(e) {
	return e < 1024 ? `${e} B` : e < 1048576 ? `${Math.round(e / 1024)} KB` : `${(e / 1048576).toFixed(1)} MB`;
}
function Ve(e) {
	let t = e.trim().split(/\s+/).filter(Boolean);
	return t.length ? (t.length === 1 ? t[0].slice(0, 2) : t[0][0] + t[t.length - 1][0]).toUpperCase() : "?";
}
function He(e) {
	var t, n;
	if (!e || !/<ul/i.test(e)) return {
		html: e,
		sources: []
	};
	let r = new DOMParser().parseFromString(`<body>${e}</body>`, "text/html").body, i = r.lastElementChild;
	for (; r.lastChild && r.lastChild !== i && !((t = r.lastChild.textContent) == null ? "" : t).trim();) r.lastChild.remove();
	if (!i || i.tagName !== "UL" || r.lastChild !== i) return {
		html: e,
		sources: []
	};
	let a = Array.from(i.children), o = [];
	for (let t of a) {
		var s, c, l, u;
		let n = t.tagName === "LI" && t.children.length === 1 ? t.firstElementChild : null, r = (n == null ? void 0 : n.tagName) === "A" ? (s = n.getAttribute("href")) == null ? "" : s : "";
		if (!n || !/^https?:/i.test(r) || ((c = t.textContent) == null ? "" : c).trim() !== ((l = n.textContent) == null ? "" : l).trim()) return {
			html: e,
			sources: []
		};
		o.push({
			href: r,
			title: ((u = n.textContent) == null ? "" : u).trim() || r
		});
	}
	return i.remove(), !((n = r.textContent) == null ? "" : n).trim() || !o.length ? {
		html: e,
		sources: []
	} : {
		html: r.innerHTML,
		sources: o
	};
}
function Ue(e) {
	try {
		return new URL(e).hostname.replace(/^www\./, "");
	} catch {
		return "";
	}
}
var We = (e, t, n, r) => Math.min(n, Math.max(t, typeof e == "number" && Number.isFinite(e) ? Math.round(e) : r)), H = (e, t) => typeof e == "string" ? e.trim().slice(0, t) : "", Ge = (e, t, n) => t.includes(e) ? e : n, Ke = (e) => typeof e == "string" && /^https?:\/\//i.test(e.trim()) ? e.trim() : null;
function qe(e) {
	var t;
	if (!e || typeof e != "object" || Array.isArray(e)) return null;
	let n = e, r = (t = Ke(n.avatar_url)) == null ? "" : t, i = n.look && typeof n.look == "object" ? Ne(n.look) : r ? {
		...le,
		kind: "image"
	} : null;
	return {
		id: typeof n.id == "string" && n.id ? n.id : null,
		name: H(n.name, 40),
		avatar_url: r,
		look: i
	};
}
function Je(e) {
	var t, n, r;
	let i = qe(e), a = e && typeof e == "object" ? e : {};
	return {
		id: (t = i == null ? void 0 : i.id) == null ? null : t,
		name: (i == null ? void 0 : i.name) || "Ollie",
		role: H(a.role, 60),
		avatar_url: (n = i == null ? void 0 : i.avatar_url) == null ? "" : n,
		look: (r = i == null ? void 0 : i.look) == null ? le : r,
		greeting: typeof a.greeting == "string" ? a.greeting.trim().slice(0, 300) : ""
	};
}
function Ye(e, t) {
	var n;
	return e ? {
		id: (n = e.id) == null ? t.id : n,
		name: e.name || t.name,
		...e.look ? {
			look: e.look,
			avatar_url: e.avatar_url
		} : {
			look: t.look,
			avatar_url: t.avatar_url
		}
	} : t;
}
function Xe(e) {
	var t, n, r;
	let i = e == null ? {} : e, a = Array.isArray(i.suggestions) ? i.suggestions.map((e) => H(e, 60)).filter((e) => e.length >= 2).slice(0, 4) : [], o = Array.isArray(i.team) ? i.team.filter((e) => e && typeof e.name == "string").slice(0, 3).map((e) => ({
		name: e.name.trim().slice(0, 40),
		avatar_url: Ke(e.avatar_url)
	})) : [], s = /* @__PURE__ */ new Set(), c = Array.isArray(i.topics) ? i.topics.filter((e) => e && typeof e.id == "string" && e.id && !s.has(e.id) && s.add(e.id)).map((e) => ({
		id: e.id,
		label: H(e.label, 40)
	})).filter((e) => e.label.length >= 2).slice(0, 8) : [], l = ze((t = i.brand) == null ? void 0 : t.color) ? i.brand.color.trim() : null, u = {
		name: H((n = i.brand) == null ? void 0 : n.name, 80) || H(i.workspace_name, 80),
		color: l
	};
	return {
		workspace_name: H(i.workspace_name, 80) || u.name,
		brand_color: ze(i.brand_color) ? i.brand_color.trim() : l,
		greeting: typeof i.greeting == "string" ? i.greeting : "",
		help_center_url: Ke(i.help_center_url),
		site_url: Ke(i.site_url),
		site_name: H(i.site_name, 80),
		require_email: i.require_email === !0,
		locale: (r = i.locale) == null ? null : r,
		avatar_url: Ke(i.avatar_url),
		launcher_icon_url: Ke(i.launcher_icon_url),
		theme: Ge(i.theme, [
			"auto",
			"light",
			"dark"
		], "auto"),
		position: Ge(i.position, ["right", "left"], "right"),
		offset_x: We(i.offset_x, 0, 200, 20),
		offset_y: We(i.offset_y, 0, 200, 20),
		z_index: We(i.z_index, 0, et, 0),
		launcher: Ge(i.launcher, ["icon", "label"], "icon"),
		launcher_label: H(i.launcher_label, 24),
		radius: Ge(i.radius, [
			"square",
			"soft",
			"round"
		], "soft"),
		title: H(i.title, 40),
		subtitle: H(i.subtitle, 80),
		suggestions: a,
		sound: i.sound === !0,
		attachments: i.attachments !== !1,
		attachment_extensions: Array.isArray(i.attachment_extensions) ? i.attachment_extensions.filter((e) => typeof e == "string").map((e) => e.trim().toLowerCase()).filter((e) => /^\.[a-z0-9]{1,10}$/.test(e)).slice(0, 60) : null,
		voice_messages: i.voice_messages === !0,
		voice_max_seconds: We(i.voice_max_seconds, 5, 300, 60),
		team: o,
		ai_answers: i.ai_answers === !0,
		bot: Je(i.bot),
		topics: c,
		open: i.open !== !1,
		offline_message: typeof i.offline_message == "string" ? i.offline_message.trim().slice(0, 300) : "",
		intro: typeof i.intro == "string" ? i.intro.trim().slice(0, 200) : "",
		chat_welcome: i.chat_welcome !== !1,
		language: typeof i.language == "string" ? i.language.trim() : "",
		brand: u
	};
}
function Ze(e) {
	return (e == null ? void 0 : e.attachments) !== !1 && ((e == null ? void 0 : e.attachment_extensions) == null || e.attachment_extensions.length > 0);
}
function Qe(e, t) {
	if (t) {
		let n = e.name.lastIndexOf(".");
		if (n < 1 || !t.includes(e.name.slice(n).toLowerCase())) return "type";
	}
	return e.size > 26214400 ? "size" : null;
}
var $e = {
	square: {
		panel: 6,
		bubble: 6,
		launcher: "10px",
		ctl: "4px",
		card: 4,
		bar: 4,
		av: "4px"
	},
	soft: {
		panel: 16,
		bubble: 14,
		launcher: "16px",
		ctl: "8px",
		card: 10,
		bar: 10,
		av: "6px"
	},
	round: {
		panel: 24,
		bubble: 20,
		launcher: "999px",
		ctl: "999px",
		card: 16,
		bar: 22,
		av: "999px"
	}
}, et = 2147483647;
function tt(e) {
	var t, n, r;
	let i = $e[(t = e.radius) == null ? "soft" : t], a = {
		"--r-panel": `${i.panel}px`,
		"--r-bubble": `${i.bubble}px`,
		"--r-launcher": i.launcher,
		"--r-ctl": i.ctl,
		"--r-card": `${i.card}px`,
		"--r-bar": `${i.bar}px`,
		"--r-av": i.av,
		"--ox": `var(--opendesk-offset-x, ${(n = e.offset_x) == null ? 20 : n}px)`,
		"--oy": `var(--opendesk-offset-y, ${(r = e.offset_y) == null ? 20 : r}px)`,
		"--oz": `var(--opendesk-z-index, ${e.z_index || 2147483e3})`
	};
	if (ze(e.brand_color)) {
		let t = e.brand_color.startsWith("#") ? e.brand_color : `#${e.brand_color}`;
		a["--brand"] = `var(--opendesk-brand, ${t})`, a["--brand-fg"] = `var(--opendesk-brand-text, ${Re(t)})`;
	} else a["--brand"] = "var(--opendesk-brand)", a["--brand-fg"] = "var(--opendesk-brand-text)";
	return a;
}
function nt(e, t) {
	let n = tt(t);
	for (let [t, r] of Object.entries(n)) e.style.setProperty(t, r);
}
function rt(e = typeof location > "u" ? void 0 : location.href) {
	if (!e) return;
	let t;
	try {
		t = new URL(e);
	} catch {
		return;
	}
	if (t.protocol !== "https:") return;
	t.hash = "", t.username = "", t.password = "";
	let n = t.href;
	return n.length > 500 && (n = (t.origin + t.pathname).slice(0, 500)), n;
}
// widget/src/api.ts
var it = class extends Error {
	constructor(e, t, n) {
		super(n), this.status = e, this.code = t;
	}
}, U = encodeURIComponent;
function at(e) {
	var t;
	return e ? Array.isArray(e) ? e : (t = e.data) == null ? [] : t : [];
}
var ot = class {
	constructor(e, t, n) {
		this.base = e, this.key = t, this.fetcher = n, this.visitorToken = null;
	}
	async req(e, t, n, r = !0) {
		var i;
		let a = { Accept: "application/json" }, o;
		n instanceof FormData ? o = n : n !== void 0 && (a["Content-Type"] = "application/json", o = JSON.stringify(n)), r && this.visitorToken && (a.Authorization = `Visitor ${this.visitorToken}`);
		let s;
		try {
			s = await this.fetcher(this.base + t, {
				method: e,
				headers: a,
				body: o,
				credentials: "omit"
			});
		} catch {
			throw new it(0, "network_error", "Can't reach the server");
		}
		if (!s.ok) {
			let e = "error", t = `Request failed (${s.status})`;
			try {
				var c;
				let n = await s.json();
				e = (c = n.code) == null ? e : c, t = n.detail || n.title || t;
			} catch {}
			throw new it(s.status, e, t);
		}
		if (s.status !== 204 && ((i = s.headers.get("content-type")) == null ? "" : i).includes("json")) return await s.json();
	}
	config() {
		return this.req("GET", `/v1/widget/config?key=${encodeURIComponent(this.key)}`, void 0, !1);
	}
	async session(e = {}) {
		var t;
		let n = await this.req("POST", "/v1/widget/session", {
			key: this.key,
			visitor_token: (t = this.visitorToken) == null ? void 0 : t,
			...e
		}, !1);
		return this.visitorToken = n.visitor_token, n;
	}
	async endSession() {
		this.visitorToken && await this.req("DELETE", "/v1/widget/session");
	}
	verification(e, t) {
		return this.req("POST", "/v1/widget/verification", e ? {
			resend: !0,
			locale: t
		} : { locale: t });
	}
	async conversations() {
		return at(await this.req("GET", "/v1/widget/conversations"));
	}
	async start(e, t, n, r) {
		var i, a;
		let o = await this.req("POST", "/v1/widget/conversations", {
			body: e,
			attachment_ids: t,
			page_url: n,
			topic_id: r
		});
		return {
			conversation: (i = o.conversation) == null ? o : i,
			message: (a = o.message) == null ? null : a
		};
	}
	async messages(e) {
		return at(await this.req("GET", `/v1/widget/conversations/${U(e)}/messages`));
	}
	send(e, t, n, r) {
		return this.req("POST", `/v1/widget/conversations/${U(e)}/messages`, {
			body: t,
			attachment_ids: n,
			page_url: r
		});
	}
	seen(e) {
		return this.req("POST", `/v1/widget/conversations/${U(e)}/seen`, {});
	}
	typing(e) {
		return this.req("POST", `/v1/widget/conversations/${U(e)}/typing`, {});
	}
	handoff(e) {
		return this.req("POST", `/v1/widget/conversations/${U(e)}/handoff`, {});
	}
	decide(e, t, n) {
		return this.req("POST", `/v1/widget/conversations/${U(e)}/actions/${U(t)}`, { decision: n });
	}
	rate(e, t, n) {
		return this.req("POST", `/v1/widget/conversations/${U(e)}/messages/${U(t)}/rating`, { rating: n });
	}
	upload(e) {
		let t = new FormData();
		return t.append("file", e), this.req("POST", "/v1/widget/attachments", t);
	}
};
// widget/src/ai.ts
function st(e) {
	var t;
	return ((t = e.author) == null ? void 0 : t.type) === "system" && e.ai === !0;
}
function ct(e) {
	var t;
	if (((t = e.author) == null ? void 0 : t.type) !== "api" || e.ai) return null;
	let n = qe(e.author.bot);
	return n != null && n.look ? {
		id: n.id,
		name: n.name,
		avatar_url: n.avatar_url,
		look: n.look
	} : null;
}
function lt(e) {
	return e.some((e) => {
		var t;
		return e.direction === "outbound" && ((t = e.author) == null ? void 0 : t.type) === "user";
	});
}
function ut(e) {
	return (e == null ? void 0 : e.ai_handoff) === !0;
}
function dt(e) {
	return e.handedOff || ut(e.conversation) || e.conversation && (e.conversation.status === "solved" || e.conversation.status === "closed") || lt(e.msgs) ? !1 : e.aiAnswers || e.msgs.some(st);
}
function ft(e) {
	for (let t = e.length - 1; t >= 0; t--) if (st(e[t])) return e[t];
	return null;
}
function pt(e, t) {
	var n;
	return e.status === "pending" ? (n = t == null ? void 0 : t.status) == null ? "pending" : n : e.status;
}
// widget/src/i18n.ts
var mt = {
	chatWith: "Chat with {name}",
	support: "Support",
	openChat: "Open chat",
	openChatUnread: "Open chat, {count} new",
	dismiss: "Dismiss",
	closeChat: "Close chat",
	greeting: "Hi there. How can we help?",
	replyTime: "We usually reply within a few hours.",
	unavailable: "Chat is unavailable",
	unavailableHint: "Check your connection and try again later.",
	sendMessage: "Send us a message",
	yourConversations: "Your conversations",
	olderConversations: "See older conversations",
	allConversations: "All your conversations",
	backHome: "Back",
	conversation: "Conversation",
	newConversation: "New conversation",
	typing: "{name} is typing…",
	searchHelp: "Search the help center",
	poweredBy: "Powered by opendesk",
	back: "Back to conversations",
	emptyHint: "Ask us anything. We'll reply here, and by email if you leave one.",
	automated: "Automated",
	notSent: "Not sent.",
	retry: "Retry",
	sending: "Sending…",
	captureHint: "Leave your email so we can reply if you step away.",
	name: "Name",
	email: "Email",
	emailPlaceholder: "you@company.com",
	invalidEmail: "Enter a valid email address.",
	saveFailed: "Couldn't save that. Try again.",
	saving: "Saving…",
	continue: "Continue",
	verifyThanks: "Thanks for your details",
	verifySent: "We sent an email to {email}. You can keep chatting with us. Open the link in it to confirm the address is yours, so the team knows it's really you.",
	verifyNotSent: "Your email address isn't confirmed yet",
	verifySend: "Send confirmation email",
	verifyResend: "Resend email",
	verifyResent: "Sent again. Check your inbox and spam folder.",
	verifyWait: "Wait a moment before asking for another email.",
	verifyFailed: "Couldn't send the email. Try again.",
	verifiedNow: "Your email address is confirmed",
	verifiedMerged: "This chat is now with your other conversations under {email}. The team's replies reach you there by email.",
	dropFiles: "Drop files to attach",
	removeFile: "Remove {name}",
	fileTypeRefused: "{name} can't be sent here. Try another file type.",
	fileTooLarge: "{name} is larger than 25 MB.",
	placeholder: "Write a message…",
	placeholderEmail: "Add your email above to start",
	message: "Message",
	attach: "Attach files",
	send: "Send",
	newMessage: "New message from {name}: {text}",
	ai: "AI",
	aiAnswer: "Answer written by AI",
	sources: "Sources",
	talkToPerson: "Talk to a person",
	handoffDone: "We've let the team know. Someone will reply here.",
	handoffFailed: "Couldn't reach the team. Try again.",
	chatWithUs: "Chat with us",
	replyTimeAi: "{name} answers right away, the team within a few hours.",
	suggested: "Suggested",
	botTyping: "{name} is writing…",
	checking: "Checking {tool}…",
	checked: "Checked {tool}",
	toolFailed: "Couldn't check {tool}",
	handedOff: "A person will reply here",
	handedOffHint: "You'll see their reply in this conversation, and by email if you left one.",
	actionPending: "Needs your confirmation",
	confirm: "Confirm",
	cancel: "Cancel",
	actionConfirmed: "Confirmed",
	actionDeclined: "Cancelled",
	actionExpired: "Expired",
	actionFailed: "Didn't go through",
	actionError: "Couldn't send that. Try again.",
	rateUp: "Helpful",
	rateDown: "Not helpful",
	ratedThanks: "Thanks for the feedback",
	jumpLatest: "Jump to latest",
	topicsTitle: "What can we help with?",
	topicsHint: "Pick a topic so your message reaches the right people.",
	placeholderTopic: "Pick a topic to start",
	changeTopic: "Change topic",
	offlineDefault: "We're away right now. Leave a message and we'll reply as soon as we're back.",
	recordVoice: "Record a voice message",
	stopRecording: "Stop recording",
	cancelRecording: "Cancel the recording",
	recording: "Recording",
	deleteRecording: "Delete the recording",
	playVoice: "Play voice message",
	pauseVoice: "Pause",
	micBlocked: "Allow the microphone in your browser to record a voice message.",
	micFailed: "Couldn't record. Check your microphone and try again.",
	voiceFileName: "Voice message"
}, ht = /* @__PURE__ */ new Set(["ar"]), gt = "en", _t = mt;
function vt() {
	return gt;
}
function yt(e = gt) {
	return ht.has(e);
}
function W(e, t) {
	let n = _t[e] || mt[e];
	return t ? n.replace(/\{(\w+)\}/g, (e, n) => n in t ? String(t[n]) : e) : n;
}
function bt() {
	return new Intl.RelativeTimeFormat(gt, {
		numeric: "auto",
		style: "narrow"
	});
}
function xt(e) {
	return e.charAt(0).toLocaleUpperCase(gt) + e.slice(1);
}
function St(e, t = Date.now()) {
	let n = Math.round((t - Date.parse(e)) / 1e3);
	if (n < 45) return bt().format(0, "second");
	let r = Math.round(n / 60);
	if (r < 60) return bt().format(-r, "minute");
	let i = Math.round(r / 60);
	if (i < 24) return bt().format(-i, "hour");
	let a = Math.round(i / 24);
	return a < 7 ? bt().format(-a, "day") : new Date(e).toLocaleDateString(gt, {
		month: "short",
		day: "numeric"
	});
}
function Ct(e) {
	return new Intl.DateTimeFormat(gt, {
		hour: "numeric",
		minute: "2-digit"
	}).format(new Date(e));
}
function wt(e, t = /* @__PURE__ */ new Date()) {
	let n = new Date(e);
	if (n.toDateString() === t.toDateString()) return xt(bt().format(0, "day"));
	let r = /* @__PURE__ */ new Date(t.getTime() - 864e5);
	return n.toDateString() === r.toDateString() ? xt(bt().format(-1, "day")) : n.toLocaleDateString(gt, {
		weekday: "short",
		month: "short",
		day: "numeric"
	});
}
// widget/src/live.ts
var Tt = (e, t) => {
	if (!t.length) return e;
	let n = { ...e.replies };
	for (let e of t) delete n[e];
	return {
		replies: n,
		closed: [...e.closed.filter((e) => !t.includes(e)), ...t].slice(-50)
	};
};
function Et(e, t, n, r) {
	let i = t.data;
	if (typeof (i == null ? void 0 : i.reply_id) != "string" || typeof i.ticket_id != "string") return e;
	let a = i.reply_id;
	if (e.closed.includes(a)) return e;
	let o = e.replies[a], s = () => ({
		id: a,
		ticket_id: i.ticket_id,
		bot: null,
		text: "",
		tools: [],
		phase: "typing",
		partial: !0,
		message_id: null,
		handoff: !1,
		action_id: null,
		at: n
	}), c = (t) => ({
		...e,
		replies: {
			...e.replies,
			[a]: t
		}
	});
	if (o && (o.phase === "done" || o.phase === "leaving") && t.type !== "ai.reply.ended") return e;
	switch (t.type) {
		case "ai.reply.started": {
			let e = qe(t.data.bot);
			return c(o ? {
				...o,
				bot: e == null ? o.bot : e,
				partial: o.text !== "" && o.partial,
				at: n
			} : {
				...s(),
				bot: e,
				partial: !1
			});
		}
		case "ai.reply.delta": {
			if (typeof t.data.text != "string" || !t.data.text) return e;
			let r = o == null ? s() : o;
			return c({
				...r,
				text: r.text + t.data.text,
				phase: "streaming",
				at: n
			});
		}
		case "ai.reply.tool": {
			let { tool: r, status: i } = t.data;
			if (typeof r != "string" || !r) return e;
			let a = i === "done" || i === "error" ? i : "running", l = o == null ? s() : o, u = [...l.tools], d = -1;
			for (let e = u.length - 1; e >= 0; e--) if (u[e].name === r && u[e].status === "running") {
				d = e;
				break;
			}
			return d >= 0 ? u[d] = {
				name: r,
				status: a
			} : u.push({
				name: r,
				status: a
			}), c({
				...l,
				tools: u,
				at: n
			});
		}
		case "ai.reply.ended": {
			let i = typeof t.data.message_id == "string" && t.data.message_id ? t.data.message_id : null;
			if (i && r(i)) return Tt(e, [a]);
			let l = o == null ? s() : o, u = l.tools.map((e) => e.status === "running" ? {
				...e,
				status: "done"
			} : e);
			return c({
				...l,
				tools: u,
				phase: i ? "done" : "leaving",
				message_id: i,
				handoff: t.data.handoff === !0,
				action_id: typeof t.data.action_id == "string" ? t.data.action_id : null,
				at: n
			});
		}
		default: return e;
	}
}
function Dt(e, t) {
	let n = [], r = !1;
	for (let i of Object.values(e.replies)) (i.message_id === t.id || t.ai === !0 && t.direction === "outbound" && i.ticket_id === t.ticket_id && (i.phase === "typing" || i.phase === "streaming")) && (n.push(i.id), r = !0);
	return {
		state: Tt(e, n),
		replaced: r
	};
}
function Ot(e, t) {
	return "id" in t ? e.replies[t.id] ? Tt(e, [t.id]) : e : Tt(e, Object.values(e.replies).filter((e) => e.phase === "done" || e.phase === "leaving" ? e.at < t.doneBefore : e.at < t.idleBefore).map((e) => e.id));
}
function kt(e, t) {
	return Object.values(e.replies).filter((e) => e.ticket_id === t);
}
// widget/src/links.ts
var At = /\b(?:https?:\/\/|www\.)[^\s<>"'`]+/gi, jt = /\b[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]{1,63}(?:\.[A-Za-z0-9-]{1,63})*\.[A-Za-z]{2,24}\b/g, Mt = /^(?:https?:\/\/|www\.)\S+$/i, Nt = /[.,;:!?…'"»)\]}]$/, Pt = /* @__PURE__ */ new Set([
	"A",
	"CODE",
	"PRE"
]), Ft = 40;
function It(e) {
	let t = e;
	for (; t && Nt.test(t);) {
		var n, r;
		if (t.endsWith(")") && ((n = t.match(/\(/g)) == null ? [] : n).length >= ((r = t.match(/\)/g)) == null ? [] : r).length) break;
		t = t.slice(0, -1);
	}
	return t;
}
function Lt(e) {
	try {
		return decodeURIComponent(e);
	} catch {
		return e;
	}
}
function Rt(e) {
	let t;
	try {
		t = new URL(e);
	} catch {
		return e.length > Ft ? `${e.slice(0, 38)}…` : e;
	}
	let n = t.hostname.replace(/^www\./i, ""), r = Lt(t.pathname).replace(/\/+$/, "");
	if (!r) return n;
	let i = `${n}${r}`;
	if (i.length <= Ft) return i;
	let a = n;
	for (let e of r.split("/").filter(Boolean)) {
		if (`${a}/${e}/…`.length > Ft) break;
		a = `${a}/${e}`;
	}
	return `${a}/…`;
}
function zt(e) {
	return /^www\./i.test(e) ? `https://${e}` : e;
}
function Bt(e, t, n) {
	let r = e.createElement("a");
	return r.setAttribute("href", t), r.setAttribute("target", "_blank"), r.setAttribute("rel", "noopener noreferrer nofollow"), r.textContent = n, r;
}
function Vt(e, t) {
	var n;
	let r = e.data, i = [];
	At.lastIndex = 0;
	for (let e = At.exec(r); e; e = At.exec(r)) {
		let t = It(e[0]), n = zt(t);
		try {
			let e = new URL(n);
			if (!/^https?:$/.test(e.protocol) || !/^[^.]+(?:\.[^.]+)+$/.test(e.hostname)) continue;
		} catch {
			continue;
		}
		i.push({
			start: e.index,
			end: e.index + t.length,
			href: n,
			label: Rt(n)
		});
	}
	jt.lastIndex = 0;
	for (let e = jt.exec(r); e; e = jt.exec(r)) {
		let t = e.index, n = t + e[0].length;
		i.some((e) => t < e.end && n > e.start) || i.push({
			start: t,
			end: n,
			href: `mailto:${e[0]}`,
			label: e[0]
		});
	}
	if (!i.length) return;
	i.sort((e, t) => e.start - t.start);
	let a = t.createDocumentFragment(), o = 0;
	for (let e of i) e.start < o || (e.start > o && a.appendChild(t.createTextNode(r.slice(o, e.start))), a.appendChild(Bt(t, e.href, e.label)), o = e.end);
	o < r.length && a.appendChild(t.createTextNode(r.slice(o))), (n = e.parentNode) == null || n.replaceChild(a, e);
}
function Ht(e, t) {
	for (let i of Array.from(e.childNodes)) {
		if (i.nodeType === 3) {
			Vt(i, t);
			continue;
		}
		if (i.nodeType !== 1) continue;
		let e = i;
		if (e.tagName === "A") {
			var n, r;
			let t = (n = e.getAttribute("href")) == null ? "" : n;
			/^https?:/i.test(t) && Mt.test(((r = e.textContent) == null ? "" : r).trim()) && (e.textContent = Rt(t));
		} else Pt.has(e.tagName) || Ht(e, t);
	}
}
function Ut(e) {
	if (!e || !/https?:|www\.|@/i.test(e)) return e;
	let t = document.implementation.createHTMLDocument(""), n = t.createElement("div");
	return n.innerHTML = e, Ht(n, t), n.innerHTML;
}
// widget/src/markdown.ts
var Wt = /[ \t]*\[\d{1,3}(?:\s*,\s*\d{1,3})*\](?!\()/g, Gt = /[ \t]*\[\d{0,3}(?:\s*,\s*\d{0,3})*$/;
function Kt(e, t = !1) {
	let n = e.replace(Wt, "");
	return t && (n = n.replace(Gt, "")), n;
}
function qt(e) {
	var t, n, r;
	let i = e;
	if ((((t = i.match(/```/g)) == null ? [] : t).length & 1) == 1) return i;
	if ((((n = i.match(/\*\*/g)) == null ? [] : n).length & 1) == 1) {
		let e = i.lastIndexOf("**");
		i = i.slice(0, e) + i.slice(e + 2);
	}
	if ((((r = i.replace(/```/g, "").match(/`/g)) == null ? [] : r).length & 1) == 1) {
		let e = i.lastIndexOf("`");
		i = i.slice(0, e) + i.slice(e + 1);
	}
	return i = i.replace(/\[([^\]\n]*)\]\([^)\s]*$/, "$1").replace(/\[([^\]\n]*)$/, "$1"), i;
}
var Jt = /^(https?:\/\/|mailto:)/i, Yt = /(\*\*([^*\n]+?)\*\*)|(`([^`\n]+?)`)|(\[([^\]\n]+)\]\(([^)\s]+)\))|((^|[^\w*])\*([^*\s][^*\n]*?)\*(?![\w*]))|(https?:\/\/[^\s<>()]+[^\s<>().,;:!?'"])/g;
function Xt(e, t, n) {
	return v("a", {
		key: n,
		href: e,
		target: "_blank",
		rel: "noopener noreferrer nofollow"
	}, t);
}
function Zt(e) {
	let t = [], n = 0, r = 0, i = new RegExp(Yt.source, "g");
	for (let a = i.exec(e); a; a = i.exec(e)) a.index > n && t.push(e.slice(n, a.index)), a[1] ? t.push(v("strong", { key: r++ }, Zt(a[2]))) : a[3] ? t.push(v("code", { key: r++ }, a[4])) : a[5] ? t.push(Jt.test(a[7]) ? Xt(a[7], Zt(a[6]), r++) : a[6]) : a[8] ? (a[9] && t.push(a[9]), t.push(v("em", { key: r++ }, Zt(a[10])))) : a[11] && t.push(Xt(a[11], Rt(a[11]), r++)), n = a.index + a[0].length;
	return n < e.length && t.push(e.slice(n)), t;
}
var Qt = /^\s{0,3}[-*+]\s+(.*)$/, $t = /^\s{0,3}\d{1,3}[.)]\s+(.*)$/, en = /^\s{0,3}#{1,6}\s+(.*)$/, tn = /^\s{0,3}>\s?(.*)$/, nn = /^\s{0,3}```/;
function rn(e, t = !1) {
	let n = Kt(e.replace(/\r\n?/g, "\n"), t);
	t && (n = qt(n));
	let r = n.split("\n"), i = [], a = [], o = 0, s = () => {
		if (!a.length) return;
		let e = [];
		a.forEach((t, n) => {
			n && e.push(v("br", { key: `b${n}` })), e.push(...Zt(t));
		}), i.push(v("p", { key: o++ }, e)), a = [];
	};
	for (let e = 0; e < r.length; e++) {
		let t = r[e];
		if (nn.test(t)) {
			s();
			let t = [];
			for (e++; e < r.length && !nn.test(r[e]); e++) t.push(r[e]);
			i.push(v("pre", { key: o++ }, v("code", null, t.join("\n"))));
			continue;
		}
		let n = Qt.test(t) ? Qt : $t.test(t) ? $t : null;
		if (n) {
			s();
			let t = [];
			for (; e < r.length && n.test(r[e]); e++) t.push(v("li", { key: t.length }, Zt(n.exec(r[e])[1])));
			e--, i.push(v(n === Qt ? "ul" : "ol", { key: o++ }, t));
			continue;
		}
		let c = en.exec(t);
		if (c) s(), i.push(v("p", { key: o++ }, v("strong", null, Zt(c[1]))));
		else if (tn.test(t)) {
			s();
			let t = [];
			for (; e < r.length && tn.test(r[e]); e++) t.push(tn.exec(r[e])[1]);
			e--, i.push(v("blockquote", { key: o++ }, Zt(t.join(" "))));
		} else t.trim() ? a.push(t.trim()) : s();
	}
	return s(), i;
}
function an(e) {
	return Kt(e).replace(/```[\s\S]*?```/g, " ").replace(/\[([^\]]+)\]\([^)]+\)/g, "$1").replace(/[*_`#>]+/g, "").replace(/\s+/g, " ").trim();
}
// widget/src/realtime.ts
function on(e, t) {
	try {
		let n = e.split(".")[1];
		if (!n) return null;
		let r = n.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(n.length / 4) * 4, "="), i = JSON.parse(atob(r))[t];
		return typeof i == "string" ? i : null;
	} catch {
		return null;
	}
}
var sn = class {
	constructor(e, t, n, r, i, a) {
		this.factory = e, this.url = t, this.contactId = r, this.refresh = i, this.h = a, this.socket = null, this.channel = null, this.refreshing = !1, this.lastTyping = 0, this.token = n;
	}
	start() {
		let e = on(this.token, "wid");
		if (!e || !this.url) return;
		let t = this.factory(this.url, () => ({ token: this.token }));
		this.socket = t;
		let n = !1;
		t.onOpen(() => {
			var e, t, r, i;
			(e = (t = this.h).onStatus) == null || e.call(t, !0), n && ((r = (i = this.h).onReconnect) == null || r.call(i)), n = !1;
		});
		let r = () => {
			var e, t;
			n = !0, (e = (t = this.h).onStatus) == null || e.call(t, !1), this.refreshing || (this.refreshing = !0, this.refresh().then((e) => this.token = e).catch(() => {}).finally(() => this.refreshing = !1));
		};
		t.onError(r), t.onClose(r), t.connect();
		let i = t.channel(`contact:${e}:${this.contactId}`, {});
		i.on("event", (e) => this.h.onEvent(e)), i.on("typing", (e) => this.h.onTyping(e)), i.on("live", (e) => {
			var t, n;
			e && typeof e == "object" && typeof e.type == "string" && e.data && ((t = (n = this.h).onLive) == null || t.call(n, e));
		}), i.join(), this.channel = i;
	}
	typing(e) {
		let t = Date.now();
		!this.channel || !this.h.sendTyping || t - this.lastTyping < 3e3 || (this.lastTyping = t, this.h.sendTyping(e).catch(() => {}));
	}
	typingDone() {
		this.lastTyping = 0;
	}
	stop() {
		var e, t;
		(e = this.channel) == null || e.leave(), (t = this.socket) == null || t.disconnect(), this.channel = null, this.socket = null;
	}
}, G = null;
function cn() {
	var e;
	if (G) {
		G.state === "suspended" && G.resume().catch(() => {});
		return;
	}
	let t = (e = window.AudioContext) == null ? window.webkitAudioContext : e;
	if (t) try {
		G = new t();
	} catch {
		G = null;
	}
}
function ln() {
	if (!G || G.state !== "running") return;
	let e = G.currentTime, t = G.createGain();
	t.gain.value = .12, t.connect(G.destination), [[880, 0], [1318.5, .11]].forEach(([n, r]) => {
		let i = G.createOscillator(), a = G.createGain();
		i.type = "sine", i.frequency.value = n, a.gain.setValueAtTime(0, e + r), a.gain.linearRampToValueAtTime(.5, e + r + .012), a.gain.exponentialRampToValueAtTime(1e-4, e + r + .42), i.connect(a).connect(t), i.start(e + r), i.stop(e + r + .45);
	});
}
// widget/src/storage.ts
var un = {};
function dn(e) {
	var t;
	try {
		let t = window.localStorage.getItem(e);
		if (t !== null) return t;
	} catch {}
	return (t = un[e]) == null ? null : t;
}
function fn(e, t) {
	t === null ? delete un[e] : un[e] = t;
	try {
		t === null ? window.localStorage.removeItem(e) : window.localStorage.setItem(e, t);
	} catch {}
}
// node_modules/.pnpm/preact@11.2.0/node_modules/preact/hooks/dist/hooks.mjs
var pn, K, mn, hn, gn = Object.is, _n = 0, vn = [], yn = [], q = e, bn = q.__b, xn = q.__r, Sn = q.diffed, Cn = q.__c, wn = q.unmount, Tn = q.__;
function En(e, t) {
	q.__h && q.__h(K, e, _n || t), _n = 0;
	var n = K.__H || (K.__H = {
		__: [],
		__h: []
	});
	return e >= n.__.length && n.__.push({}), n.__[e];
}
function J(e) {
	return _n = 1, Dn(Ln, e);
}
function Dn(e, t, n) {
	var r = En(pn++, 2);
	if (r.t = e, !r.__c && (r.__ = [n ? n(t) : Ln(void 0, t), function(e) {
		var t = (r.__N || r.__)[0], n = r.t(t, e);
		gn(t, n) || (r.__N = [n, r.__[1]], r.__c.setState({}));
	}], r.__c = K, !K.__f)) {
		K.__f = !0;
		var i = K.shouldComponentUpdate;
		K.shouldComponentUpdate = function(e, t, n) {
			var r = this.__H;
			if (!r) return !0;
			var a = !1, o = this.props != e;
			if (r.__.some(function(e) {
				e.__N && (a = !0, gn(e.__[0], e.__N[0]) || (o = !0));
			}), i) {
				var s = i.call(this, e, t, n);
				return a ? s || o : s;
			}
			return !a || o;
		};
	}
	return r.__;
}
function Y(e, t) {
	var n = En(pn++, 3);
	!q.__s && In(n.__H, t) && (n.__P = !0, n.__ = e, n.u = t, K.__H.__h.push(n));
}
function On(e, t) {
	var n = En(pn++, 4);
	!q.__s && In(n.__H, t) && (n.__P = !1, n.__ = e, n.u = t, K.__h.push(n));
}
function X(e) {
	return _n = 5, kn(function() {
		return { current: e };
	}, []);
}
function kn(e, t) {
	var n = En(pn++, 7);
	return In(n.__H, t) && (n.__ = e(), n.__H = t), n.__;
}
function An() {
	var e;
	do {
		for (; e = yn.shift();) try {
			Pn(e);
		} catch (t) {
			q.__e(t, { __: (e = e.__P) && e.__v });
		}
		for (; e = vn.shift();) {
			var t = e.__H;
			if (e.__P && t) try {
				t.__h.some(Pn), t.__h.some(Fn), t.__h = [];
			} catch (n) {
				t.__h = [], q.__e(n, e.__v);
			}
		}
	} while (yn.length);
}
q.__b = function(e) {
	K = null, bn && bn(e);
}, q.__ = function(e, t) {
	e && t.__k && t.__k.__m && (e.__m = t.__k.__m), Tn && Tn(e, t);
}, q.__r = function(e) {
	xn && xn(e), pn = 0;
	var t = (K = e.__c).__H;
	t && (mn == K ? K.__h = [] : (t.__h.some(Pn), t.__h.some(Fn), pn = 0), t.__h = [], t.__.some(function(e) {
		e.__N && (e.__ = e.__N), e.u = e.__N = void 0;
	})), mn = K;
}, q.diffed = function(e) {
	Sn && Sn(e);
	var t = e.__c;
	t && t.__H && (t.__H.__h.length && Nn(vn.push(t)), t.__H.__.some(function(e) {
		e.u && (e.__H = e.u);
	})), mn = K = null;
}, q.__c = function(e, t) {
	t.some(function(e) {
		try {
			e.__h.some(Pn), e.__h = e.__h.filter(function(e) {
				return !e.__ || Fn(e);
			});
		} catch (t) {
			e.__h = [function() {
				throw t;
			}];
		}
	}), Cn && Cn(e, t);
}, q.unmount = function(e) {
	wn && wn(e);
	var t, n, r = e.__c;
	r && r.__H && (r.__H.__.some(function(r) {
		try {
			if (r.__P && r.__c) {
				if (n === void 0) {
					for (n = e.__; n && (!n.__c || !n.__c.__P);) n = n.__;
					n = n && n.__c;
				}
				r.__P = n, Nn(yn.push(r));
			} else Pn(r);
		} catch (e) {
			t = e;
		}
	}), r.__H = void 0, t && q.__e(t, r.__v));
};
var jn = typeof requestAnimationFrame == "function";
function Mn(e) {
	var t, n = function() {
		clearTimeout(r), jn && cancelAnimationFrame(t), setTimeout(e);
	}, r = setTimeout(n, 35);
	jn && (t = requestAnimationFrame(n));
}
function Nn(e) {
	e != 1 && hn == q.requestAnimationFrame || ((hn = q.requestAnimationFrame) || Mn)(An);
}
function Pn(e) {
	var t = K, n = e.__c;
	typeof n == "function" && (e.__c = void 0, n()), K = t;
}
function Fn(e) {
	var t = K;
	e.__c = e.__(), K = t;
}
function In(e, t) {
	return !e || e.length != t.length || t.some(function(t, n) {
		return !gn(t, e[n]);
	});
}
function Ln(e, t) {
	return typeof t == "function" ? t(e) : t;
}
// widget/src/store.ts
var Rn = () => ({
	open: !1,
	view: "home",
	config: null,
	session: null,
	conversations: null,
	active: null,
	topic: null,
	queued: null,
	messages: {},
	typing: {},
	unread: 0,
	teaser: null,
	error: null,
	booting: !0,
	lang: "en",
	handoff: {},
	awaiting: {},
	live: {
		replies: {},
		closed: []
	},
	swapped: {},
	ratings: {},
	actions: {},
	preview: !1,
	dark: null,
	verify: {
		busy: !1,
		note: null,
		verifiedNow: !1,
		closed: !1,
		merged: null
	}
}), zn = class {
	constructor(e = {}) {
		this.subs = /* @__PURE__ */ new Set(), this.state = {
			...Rn(),
			...e
		};
	}
	get() {
		return this.state;
	}
	set(e) {
		let t = typeof e == "function" ? e(this.state) : e;
		t && Object.keys(t).length !== 0 && (this.state = {
			...this.state,
			...t
		}, this.subs.forEach((e) => e()));
	}
	subscribe(e) {
		return this.subs.add(e), () => {
			this.subs.delete(e);
		};
	}
};
function Bn(e) {
	let [, t] = J(0);
	return Y(() => e.subscribe(() => t((e) => e + 1)), [e]), e.get();
}
// widget/src/controller.ts
var Vn = "__new", Hn = 5e3, Un = 3e4, Wn = 1e4, Gn = 200, Kn = 0, qn = class {
	constructor(e) {
		var t;
		this.env = e, this.live = null, this.identity = {}, this.listeners = {
			message: /* @__PURE__ */ new Set(),
			open: /* @__PURE__ */ new Set(),
			close: /* @__PURE__ */ new Set()
		}, this.typingTimers = {}, this.sweepTimer = null, this.announce = () => {}, this.onVisible = () => {
			typeof document < "u" && !document.hidden && this.s.active && this.markSeen(this.s.active);
		}, this.api = new ot(e.base, e.key, e.fetcher), this.store = (t = e.store) == null ? new zn() : t, this.persist = e.persist !== !1, this.storageKey = `od_widget_${e.key}`, this.teaserKey = `od_teaser_${e.key}`, this.api.visitorToken = this.persist ? dn(this.storageKey) : null;
	}
	get s() {
		return this.store.get();
	}
	set(e) {
		this.store.set(e);
	}
	remember(e) {
		this.persist && fn(this.storageKey, e);
	}
	on(e, t) {
		var n;
		(n = this.listeners[e]) == null || n.add(t);
	}
	emit(e, t) {
		this.listeners[e].forEach((e) => {
			try {
				e(t);
			} catch {}
		});
	}
	async boot(e) {
		try {
			this.setConfig(e == null ? await this.api.config() : e), await this.startSession();
		} catch (e) {
			this.set({ error: e instanceof Error ? e.message : W("unavailable") });
		} finally {
			this.set({ booting: !1 });
		}
	}
	setConfig(e) {
		this.set({ config: Xe(e) });
	}
	async session() {
		try {
			return await this.api.session(this.identity);
		} catch (e) {
			if (e instanceof it && (e.status === 401 || e.status === 403 || e.status === 404) && this.api.visitorToken) return this.api.visitorToken = null, this.remember(null), this.api.session(this.identity);
			throw e;
		}
	}
	async startSession() {
		var e;
		let t = await this.session();
		if (this.remember(t.visitor_token), this.set({
			session: t,
			error: null
		}), !this.s.open && !this.s.preview) {
			var n, r;
			let e = (n = t.unread_latest) == null ? null : n;
			this.set({
				unread: (r = t.unread) == null ? 0 : r,
				teaser: e && (!this.persist || dn(this.teaserKey) !== e.id) ? e : null
			});
		}
		(e = this.live) == null || e.stop(), this.live = new sn(this.env.socketFactory, t.gateway_url, t.ws_token, t.contact.id, async () => {
			let e = await this.session();
			return this.set({ session: e }), e.ws_token;
		}, {
			onEvent: (e) => this.onEvent(e),
			onTyping: (e) => {
				var t, n;
				return this.onTyping(e.ticket_id, (t = (n = e.user) == null ? void 0 : n.name) == null ? W("support") : t);
			},
			onLive: (e) => this.onLive(e),
			onReconnect: () => void this.catchUp(),
			sendTyping: (e) => this.api.typing(e)
		}), this.live.start(), this.sweepTimer || (this.sweepTimer = setInterval(() => this.sweep(), 4e3), typeof document < "u" && document.addEventListener("visibilitychange", this.onVisible)), await this.loadConversations();
	}
	async identify(e) {
		if (this.identity = {
			...this.identity,
			...e
		}, !this.s.booting) try {
			await this.startSession();
		} catch (e) {
			this.set({ error: e instanceof Error ? e.message : W("unavailable") });
		}
	}
	async catchUp() {
		await this.loadConversations();
		let e = this.s.active;
		e && await this.refresh(e);
	}
	async loadConversations() {
		try {
			let e = await this.api.conversations();
			e.sort((e, t) => Date.parse(t.last_message_at) - Date.parse(e.last_message_at)), this.set({ conversations: e });
		} catch {
			this.set((e) => {
				var t;
				return { conversations: (t = e.conversations) == null ? [] : t };
			});
		}
	}
	open() {
		this.s.open || (this.set({
			open: !0,
			unread: 0,
			teaser: null
		}), this.emit("open"), this.s.view === "thread" && this.s.active && this.markSeen(this.s.active));
	}
	close() {
		this.s.open && (this.set({ open: !1 }), this.emit("close"));
	}
	toggle() {
		this.s.open ? this.close() : this.open();
	}
	openTeaser() {
		let e = this.s.teaser;
		e && (this.open(), this.openConversation(e.ticket_id));
	}
	dismissTeaser() {
		let e = this.s.teaser;
		e && (this.persist && fn(this.teaserKey, e.id), this.set({ teaser: null }));
	}
	senderName(e) {
		var t, n, r, i, a, o;
		let s = this.s, c = st(e);
		return (t = (n = e.author.user) == null ? void 0 : n.name) == null ? c ? ((r = qe(e.author.bot)) == null ? void 0 : r.name) || ((i = s.config) == null || (i = i.bot) == null ? void 0 : i.name) || W("ai") : ((a = ct(e)) == null ? void 0 : a.name) || ((o = s.config) == null ? void 0 : o.workspace_name) || W("support") : t;
	}
	home() {
		this.set({
			view: "home",
			active: null
		}), this.loadConversations();
	}
	newConversation(e = null) {
		this.set((t) => {
			var n;
			return {
				view: "thread",
				active: null,
				topic: e,
				queued: null,
				messages: {
					...t.messages,
					[Vn]: (n = t.messages.__new) == null ? [] : n
				}
			};
		});
	}
	async startWith(e) {
		this.newConversation(), this.set({ queued: e }), await this.flushQueued();
	}
	needsTopic() {
		var e;
		let { config: t, active: n, topic: r } = this.s;
		return !n && !r && !!(t != null && (e = t.topics) != null && e.length);
	}
	async pickTopic(e) {
		this.s.active || (this.set({ topic: e }), await this.flushQueued());
	}
	async flushQueued() {
		let e = this.s.queued;
		!e || this.needsEmail() || this.needsTopic() || (this.set({ queued: null }), await this.send(e, []));
	}
	async openConversation(e) {
		this.set({
			view: "thread",
			active: e
		}), await this.refresh(e);
	}
	async refresh(e) {
		try {
			let t = await this.api.messages(e);
			this.applyMessages(e, t, !0);
		} catch {
			this.set((t) => {
				var n;
				return { messages: {
					...t.messages,
					[e]: (n = t.messages[e]) == null ? [] : n
				} };
			});
			return;
		}
		this.markSeen(e);
	}
	markSeen(e) {
		var t;
		let n = this.s;
		n.open && n.view === "thread" && n.active === e && !n.preview && (typeof document > "u" || document.hidden || ((t = n.conversations) != null && t.some((t) => t.id === e && t.unread) && this.set((t) => {
			var n, r;
			return { conversations: (n = (r = t.conversations) == null ? void 0 : r.map((t) => t.id === e ? {
				...t,
				unread: 0
			} : t)) == null ? null : n };
		}), this.api.seen(e).catch(() => {})));
	}
	applyMessages(e, t, n) {
		this.set((r) => {
			var i;
			let a = r.live, o = r.swapped;
			for (let e of t) {
				let t = Dt(a, e);
				a = t.state, t.replaced && (o = {
					...o,
					[e.id]: !0
				});
			}
			let s = {
				live: a,
				swapped: o
			};
			(r.messages[e] || n) && (s.messages = {
				...r.messages,
				[e]: Yn((i = r.messages[e]) == null ? [] : i, t)
			});
			let c = r.ratings, l = r.actions;
			for (let e of t) {
				var u;
				e.id in c && ((u = e.ai_rating) == null ? null : u) === c[e.id] && (c = { ...c }, delete c[e.id]);
				let t = e.ai_action;
				t && t.status !== "pending" && l[t.id] && (l = { ...l }, delete l[t.id]);
			}
			return s.ratings = c, s.actions = l, s;
		});
	}
	async handoff(e) {
		if (this.s.handoff[e] !== "pending" && this.s.handoff[e] !== "done") {
			this.set((t) => ({ handoff: {
				...t.handoff,
				[e]: "pending"
			} }));
			try {
				await this.api.handoff(e), this.markHandedOff(e), this.announce(W("handoffDone"));
			} catch {
				this.set((t) => ({ handoff: {
					...t.handoff,
					[e]: "failed"
				} }));
			}
		}
	}
	markHandedOff(e) {
		this.set((t) => {
			var n;
			let r = { ...t.awaiting };
			return delete r[e], {
				handoff: {
					...t.handoff,
					[e]: "done"
				},
				awaiting: r,
				conversations: ((n = t.conversations) == null ? [] : n).map((t) => t.id === e ? {
					...t,
					ai_handoff: !0
				} : t)
			};
		});
	}
	async decide(e, t, n) {
		let r = this.s.actions[t.id];
		if (!(r != null && r.busy || r != null && r.status)) {
			this.set((e) => ({ actions: {
				...e.actions,
				[t.id]: { busy: n }
			} }));
			try {
				await this.api.decide(e, t.id, n), this.set((r) => ({
					actions: {
						...r.actions,
						[t.id]: { status: n === "confirm" ? "confirmed" : "declined" }
					},
					awaiting: {
						...r.awaiting,
						[e]: Date.now()
					}
				}));
			} catch (n) {
				n instanceof it && n.status === 409 ? (this.set((e) => {
					let n = { ...e.actions };
					return delete n[t.id], { actions: n };
				}), this.refresh(e)) : this.set((e) => ({ actions: {
					...e.actions,
					[t.id]: { error: !0 }
				} }));
			}
		}
	}
	async rate(e, t, n) {
		var r;
		let i = (t.id in this.s.ratings ? this.s.ratings[t.id] : (r = t.ai_rating) == null ? null : r) === n ? null : n;
		this.set((e) => ({ ratings: {
			...e.ratings,
			[t.id]: i
		} }));
		try {
			await this.api.rate(e, t.id, i);
		} catch {
			this.set((e) => {
				if (e.ratings[t.id] !== i) return {};
				let n = { ...e.ratings };
				return delete n[t.id], { ratings: n };
			});
		}
	}
	async captureEmail(e, t) {
		this.identity = {
			...this.identity,
			name: e || void 0,
			email: t
		};
		let n = await this.session();
		this.remember(n.visitor_token), this.set({ session: n }), this.requestVerification(!1), await this.flushQueued();
	}
	async requestVerification(e) {
		var t;
		let { session: n, verify: r, preview: i } = this.s;
		if (!(i || r.busy || (n == null || (t = n.verification) == null ? void 0 : t.status) !== "unverified")) {
			this.set((e) => ({ verify: {
				...e.verify,
				busy: !0,
				note: null
			} }));
			try {
				let t = await this.api.verification(e, vt());
				this.set((n) => ({
					session: n.session ? {
						...n.session,
						verification: t
					} : n.session,
					verify: {
						...n.verify,
						busy: !1,
						note: e && t.status === "unverified" ? "resent" : null
					}
				})), e && t.status === "unverified" && this.announce(W("verifyResent"));
			} catch (e) {
				let t = e instanceof it && e.status === 429;
				this.set((e) => ({ verify: {
					...e.verify,
					busy: !1,
					note: t ? "wait" : "failed"
				} }));
			}
		}
	}
	closeVerifyNotice() {
		this.set((e) => ({ verify: {
			...e.verify,
			closed: !0
		} }));
	}
	async onVerified(e, t, n) {
		var r;
		let i = this.s.session;
		if (!i || e !== i.contact.id || t !== "verified") return;
		if (n) {
			var a, o, s;
			let e = (a = (o = (s = i.verification) == null ? void 0 : s.email) == null ? i.contact.email : o) == null ? "" : a;
			this.identity = {
				...this.identity,
				email: void 0,
				name: void 0
			}, this.api.visitorToken = null, this.remember(null), this.set((t) => ({
				view: "home",
				active: null,
				topic: null,
				queued: null,
				conversations: [],
				messages: {},
				verify: {
					...t.verify,
					busy: !1,
					note: null,
					verifiedNow: !1,
					closed: !1,
					merged: e
				}
			})), this.announce(`${W("verifiedNow")}. ${W("verifiedMerged", { email: e })}`);
			try {
				await this.startSession();
			} catch (e) {
				this.set({ error: e instanceof Error ? e.message : W("unavailable") });
			}
			return;
		}
		let c = (r = i.verification) == null ? void 0 : r.status;
		this.set((e) => ({
			session: e.session ? {
				...e.session,
				verification: {
					status: "verified",
					email: null,
					sent_at: null,
					resend_at: null
				}
			} : e.session,
			verify: {
				...e.verify,
				busy: !1,
				note: null,
				verifiedNow: c === "unverified" || e.verify.verifiedNow
			}
		})), c === "unverified" && this.announce(W("verifiedNow"));
	}
	needsEmail() {
		var e;
		let { config: t, session: n } = this.s;
		return !!(t != null && t.require_email) && !!n && !((e = n.email_collected) == null ? n.contact.email : e);
	}
	typing() {
		var e;
		let { active: t } = this.s;
		t && ((e = this.live) == null || e.typing(t));
	}
	async send(e, t) {
		var n;
		let r = e.trim();
		if (!r && !t.length) return;
		let { active: i, session: a } = this.s, o = i == null ? Vn : i, s = {
			id: `local-${++Kn}`,
			ticket_id: o,
			kind: "reply",
			direction: "inbound",
			author: {
				type: "contact",
				user: null,
				contact: (n = a == null ? void 0 : a.contact) == null ? null : n
			},
			body_html: "",
			body_text: r,
			attachments: t.map((e, t) => ({
				id: `local-file-${Kn}-${t}`,
				filename: e.name,
				content_type: e.type,
				size_bytes: e.size,
				inline: !1,
				url: e.type.startsWith("image/") || e.type.startsWith("audio/") ? URL.createObjectURL(e) : ""
			})),
			created_at: (/* @__PURE__ */ new Date()).toISOString(),
			local: "pending",
			localFiles: t
		};
		this.set((e) => {
			var t;
			return { messages: {
				...e.messages,
				[o]: [...(t = e.messages[o]) == null ? [] : t, s]
			} };
		}), await this.deliver(o, s);
	}
	async retry(e, t) {
		var n;
		let r = (n = this.s.messages[e]) == null ? void 0 : n.find((e) => e.id === t);
		r && (this.patchLocal(e, t, { local: "pending" }), await this.deliver(e, r));
	}
	patchLocal(e, t, n) {
		this.set((r) => {
			var i;
			return { messages: {
				...r.messages,
				[e]: ((i = r.messages[e]) == null ? [] : i).map((e) => e.id === t ? {
					...e,
					...n
				} : e)
			} };
		});
	}
	async deliver(e, t) {
		var n;
		(n = this.live) == null || n.typingDone();
		let r = this.s.preview ? void 0 : rt();
		try {
			var i;
			let n = [];
			for (let e of (i = t.localFiles) == null ? [] : i) n.push(await this.api.upload(e));
			let o = n.map((e) => e.id);
			if (e === "__new") {
				var a;
				let { conversation: e, message: n } = await this.api.start(t.body_text, o.length ? o : void 0, r, (a = this.s.topic) == null ? void 0 : a);
				this.set((t) => {
					var r, i;
					let a = { ...t.messages };
					delete a[Vn];
					let o = n ? [n] : [];
					return {
						active: t.active === null && t.view === "thread" ? e.id : t.active,
						messages: {
							...a,
							[e.id]: Yn((r = t.messages[e.id]) == null ? [] : r, o)
						},
						conversations: [e, ...((i = t.conversations) == null ? [] : i).filter((t) => t.id !== e.id)],
						awaiting: {
							...t.awaiting,
							[e.id]: Date.now()
						}
					};
				}), n || this.openConversation(e.id);
			} else {
				let n = await this.api.send(e, t.body_text, o.length ? o : void 0, r);
				this.set((r) => {
					var i;
					return {
						messages: {
							...r.messages,
							[e]: Jn(((i = r.messages[e]) == null ? [] : i).filter((e) => e.id !== t.id), n)
						},
						awaiting: {
							...r.awaiting,
							[e]: Date.now()
						}
					};
				}), this.touchConversation(e, n);
			}
		} catch {
			this.patchLocal(e, t.id, { local: "failed" });
		}
	}
	touchConversation(e, t) {
		this.set((n) => {
			var r;
			let i = (r = n.conversations) == null ? [] : r, a = i.find((t) => t.id === e);
			return a ? { conversations: [{
				...a,
				last_message_at: t.created_at,
				last_message_preview: t.body_text.slice(0, 140)
			}, ...i.filter((t) => t.id !== e)] } : {};
		});
	}
	onTyping(e, t) {
		this.set((n) => ({ typing: {
			...n.typing,
			[e]: t
		} })), clearTimeout(this.typingTimers[e]), this.typingTimers[e] = setTimeout(() => this.clearTyping(e), Hn);
	}
	clearTyping(e) {
		clearTimeout(this.typingTimers[e]), this.set((t) => {
			if (!(e in t.typing)) return {};
			let n = { ...t.typing };
			return delete n[e], { typing: n };
		});
	}
	clearAwaiting(e) {
		this.set((t) => {
			if (!(e in t.awaiting)) return {};
			let n = { ...t.awaiting };
			return delete n[e], { awaiting: n };
		});
	}
	onLive(e) {
		var t;
		let n = this.s.live, r = (t = e.data) == null ? void 0 : t.ticket_id;
		if (this.set((t) => ({ live: Et(t.live, e, Date.now(), (e) => Object.values(t.messages).some((t) => t.some((t) => t.id === e))) })), e.type !== "ai.reply.ended" || this.s.live === n || typeof r != "string") return;
		this.clearAwaiting(r), e.data.handoff && this.markHandedOff(r);
		let i = this.s.live.replies[e.data.reply_id];
		(i == null ? void 0 : i.phase) === "leaving" && setTimeout(() => this.set((e) => ({ live: Ot(e.live, { id: i.id }) })), Gn);
	}
	sweep() {
		let e = Date.now(), { live: t, active: n } = this.s, r = Object.values(t.replies).filter((t) => t.phase === "done" ? t.at < e - Wn : t.at < e - Un);
		r.length && (this.set((t) => ({ live: Ot(t.live, {
			idleBefore: e - Un,
			doneBefore: e - Wn
		}) })), n && r.some((e) => e.ticket_id === n) && this.refresh(n));
	}
	onEvent(e) {
		var t, n;
		if (e.type === "contact.verified") {
			let t = e.data.verification;
			this.onVerified(e.data.contact_id, t == null ? void 0 : t.status, e.data.merged === !0);
			return;
		}
		if (e.type === "message.withdrawn") {
			let t = e.data.ticket_id, n = e.data.message_id;
			t && n && this.s.messages[t] && this.set((e) => ({ messages: {
				...e.messages,
				[t]: e.messages[t].filter((e) => e.id !== n)
			} }));
			return;
		}
		if (e.type !== "message.created" && e.type !== "message.updated") return;
		let r = e.data.message, i = (t = e.data.ticket_id) == null ? r == null ? void 0 : r.ticket_id : t;
		if (!r || !i || r.kind === "note") return;
		let a = this.s;
		if (this.applyMessages(i, [r], !1), e.type === "message.updated" || (a.conversations && !a.conversations.some((e) => e.id === i) ? this.loadConversations() : this.touchConversation(i, r), r.direction !== "outbound")) return;
		this.clearTyping(i), this.clearAwaiting(i);
		let o = a.open && a.view === "thread" && a.active === i;
		a.open ? o || this.loadConversations() : this.set((e) => ({
			unread: e.unread + 1,
			teaser: e.preview ? null : r
		})), o && this.markSeen(i), (n = a.config) != null && n.sound && !a.preview && typeof document < "u" && document.hidden && ln();
		let s = this.senderName(r), c = (r.body_text || an(r.body_html.replace(/<[^>]+>/g, " "))).slice(0, 200);
		this.announce(W("newMessage", {
			name: s,
			text: c
		})), this.emit("message", {
			conversation_id: i,
			body: r.body_text,
			from: s
		});
	}
	shutdown() {
		this.stop(), this.api.endSession().catch(() => {}), this.remember(null), this.api.visitorToken = null;
	}
	stop() {
		var e;
		(e = this.live) == null || e.stop(), this.live = null, this.sweepTimer && clearInterval(this.sweepTimer), this.sweepTimer = null, typeof document < "u" && document.removeEventListener("visibilitychange", this.onVisible), Object.values(this.typingTimers).forEach(clearTimeout);
	}
};
function Jn(e, t) {
	let n = e.findIndex((e) => e.id === t.id);
	return n >= 0 ? e.map((e, r) => r === n ? t : e) : [...e, t].sort((e, t) => Date.parse(e.created_at) - Date.parse(t.created_at));
}
function Yn(e, t) {
	let n = e;
	for (let e of t) {
		if (e.direction === "inbound") {
			let t = n.find((t) => t.local === "pending" && t.body_text === e.body_text);
			t && !n.some((t) => t.id === e.id) && (n = n.filter((e) => e !== t));
		}
		n = Jn(n, e);
	}
	return n;
}
// widget/src/mock.ts
var Xn = "00000000-0000-4000-8000-00000000d3e0", Zn = "https://margin.opendeskhelp.com/a", Qn = {
	en: {
		subject: "Exporting notebooks to PDF",
		q1: "Hi! Is there a way to export a whole notebook to PDF, not just single pages?",
		a1: "<p>Yes. Open the notebook, then choose <strong>File → Export → PDF</strong> and pick <em>Entire notebook</em>.</p>",
		q2: "Perfect, that did it. Thanks!",
		a2: "Glad that worked! Let us know if anything else comes up.",
		aiSso: "Sign-in loops with SSO usually mean the identity provider's **signing certificate** changed [1]. An admin can upload the new certificate under **Settings → Security → SSO** [2], then everyone can sign in again.\n\nWhile that's sorted, admins can still sign in with email and password.",
		s1: "Set up SAML single sign-on",
		s2: "Rotate your SSO certificate",
		human: "Hi, Priya here from the Margin team. I've picked this up and I'm on it now."
	},
	ja: {
		subject: "ノートをPDFで書き出す",
		q1: "こんにちは。ページ単位ではなく、ノート全体をPDFで書き出す方法はありますか？",
		a1: "<p>はい。ノートを開いて <strong>ファイル → 書き出し → PDF</strong> を選び、<em>ノート全体</em> を指定してください。</p>",
		q2: "できました。ありがとうございます！",
		a2: "うまくいってよかったです。ほかにも何かあればお気軽にどうぞ。",
		aiSso: "SSOでサインインが繰り返される場合、IDプロバイダーの**署名証明書**が更新された可能性があります [1]。管理者が **設定 → セキュリティ → SSO** から新しい証明書をアップロードすると [2]、再びサインインできるようになります。",
		s1: "SAMLシングルサインオンを設定する",
		s2: "SSO証明書を更新する",
		human: "Marginサポートのプリヤです。こちらで引き継ぎました。"
	},
	ar: {
		subject: "تصدير الدفاتر بصيغة PDF",
		q1: "مرحبًا! هل يمكن تصدير دفتر كامل بصيغة PDF، وليس صفحات منفردة فقط؟",
		a1: "<p>نعم. افتح الدفتر، ثم اختر <strong>ملف ← تصدير ← PDF</strong> وحدّد <em>الدفتر بالكامل</em>.</p>",
		q2: "ممتاز، نجح الأمر. شكرًا!",
		a2: "يسعدنا ذلك! أخبرنا إن احتجت إلى أي شيء آخر.",
		aiSso: "تكرار تسجيل الدخول عبر SSO يعني غالبًا أن **شهادة التوقيع** لدى مزوّد الهوية قد تغيّرت [1]. يمكن للمسؤول رفع الشهادة الجديدة من **الإعدادات ← الأمان ← SSO** [2]، وبعدها يستطيع الجميع تسجيل الدخول مجددًا.",
		s1: "إعداد تسجيل الدخول الموحّد SAML",
		s2: "تحديث شهادة SSO",
		human: "مرحبًا، معك بريا من فريق Margin. تسلّمت محادثتك وأعمل عليها الآن."
	}
}, Z = {
	question: "Can you send order #4821 to my new address? It's 22 Baker Street, London.",
	lookup: "I found order **#4821**: a Margin Pro notebook set, not shipped yet, so the address can still change.\n\nShall I send it to **22 Baker Street, London** instead?",
	action: {
		title: "Change the delivery address",
		summary: "Send order #4821 to 22 Baker Street, London instead of 9 Elm Road.",
		tool: "Orders"
	},
	confirmed: "Done. Order **#4821** will now ship to 22 Baker Street, London. You'll get an updated confirmation email in a minute.",
	declined: "No problem, I've left order #4821 as it was. Anything else I can help with?"
}, $n = {
	id: "00000000-0000-4000-8000-0000000b0700",
	name: "Ollie",
	role: "",
	avatar_url: "",
	look: le,
	greeting: ""
}, er = {
	kind: "built",
	shape: "squircle",
	fill: {
		type: "gradient",
		color: "#9ff0e3",
		to: "#0b7f73"
	},
	eyes: "happy",
	mouth: "smile",
	accessory: "antenna",
	accent: "#f5a524",
	blush: !0,
	background: "none",
	emoji: ""
}, tr = {
	id: "00000000-0000-4000-8000-0000000b0701",
	name: "Pip",
	role: "Support assistant",
	avatar_url: "",
	look: er,
	greeting: "Hi, I'm Pip.\nAsk me about orders, delivery or your account."
}, nr = {
	...tr,
	id: "00000000-0000-4000-8000-0000000b0702",
	name: "Fox",
	role: "",
	greeting: "",
	look: {
		...er,
		kind: "emoji",
		emoji: "🦊",
		fill: {
			type: "solid",
			color: "#ffe2a6",
			to: "#c46f06"
		},
		background: "soft"
	}
}, rr = (e) => ({
	id: e.id,
	name: e.name,
	avatar_url: e.avatar_url,
	look: e.look
});
function ir(e, t = new URLSearchParams()) {
	var n, r, i;
	let a = {
		workspace_name: "Margin",
		brand_color: null,
		greeting: "Hi there. How can we help?",
		help_center_url: "https://margin.opendeskhelp.com",
		require_email: !1,
		locale: (n = t.get("od_ws_lang")) == null ? "en" : n,
		avatar_url: null,
		launcher_icon_url: null,
		theme: "auto",
		position: "right",
		offset_x: 20,
		offset_y: 20,
		launcher: "icon",
		launcher_label: "",
		radius: "soft",
		title: "",
		subtitle: "",
		suggestions: [
			"Where is my order?",
			"Change my delivery address",
			"I can't sign in with SSO",
			"Talk to a person"
		],
		sound: !0,
		voice_messages: t.get("od_voice") !== "0",
		voice_max_seconds: Number(t.get("od_voice_max")) || 60,
		team: [
			{
				name: "Priya",
				avatar_url: null
			},
			{
				name: "Tomás",
				avatar_url: null
			},
			{
				name: "Mei",
				avatar_url: null
			}
		],
		ai_answers: t.get("od_bot") !== "0",
		bot: $n,
		topics: [],
		open: t.get("od_closed") === null,
		offline_message: "",
		intro: "",
		chat_welcome: t.get("od_welcome") !== "0",
		language: (r = t.get("od_fixed_lang")) == null ? "" : r,
		brand: {
			name: "Margin",
			color: null
		}
	}, o = [
		{
			id: "orders",
			label: "Orders and delivery"
		},
		{
			id: "billing",
			label: "Billing and refunds"
		},
		{
			id: "account",
			label: "Account and sign-in"
		},
		{
			id: "other",
			label: "Something else"
		}
	], s = {
		wk_brand: { brand_color: "#3b5bdb" },
		wk_email: { require_email: !0 },
		wk_left: {
			position: "left",
			offset_x: 32,
			offset_y: 28,
			brand_color: "#0f766e"
		},
		wk_label: {
			launcher: "label",
			launcher_label: "",
			brand_color: "#7c3aed"
		},
		wk_round: {
			radius: "round",
			launcher: "label",
			launcher_label: "Ask us",
			brand_color: "#e8590c"
		},
		wk_square: {
			radius: "square",
			brand_color: "#111827"
		},
		wk_dark: {
			theme: "dark",
			brand_color: "#a3e635",
			title: "Margin support",
			subtitle: "Ask Ollie anything, day or night."
		},
		wk_light: { theme: "light" },
		wk_human: {
			ai_answers: !1,
			suggestions: []
		},
		wk_bot: {
			bot: tr,
			brand_color: "#0f766e"
		},
		wk_emoji: { bot: nr },
		wk_topics: { topics: o },
		wk_files: { attachment_extensions: [
			".png",
			".jpg",
			".jpeg",
			".pdf"
		] },
		wk_nofiles: {
			attachments: !1,
			attachment_extensions: []
		},
		wk_closed: {
			open: !1,
			topics: o
		},
		wk_offline: {
			open: !1,
			offline_message: "We're offline for the weekend.\nLeave a message and we'll reply on Monday morning.",
			intro: "Ask about orders, delivery or returns.\nLeave your email and we'll write back."
		},
		wk_press: {
			workspace_name: "Pressroom",
			title: "",
			brand_color: "#e11d48",
			brand: {
				name: "Pressroom",
				color: "#e11d48"
			},
			suggestions: ["Custom domains", "Import subscribers"],
			topics: [{
				id: "publishing",
				label: "Publishing help"
			}, {
				id: "payouts",
				label: "Payments and payouts"
			}]
		}
	};
	return {
		...a,
		...(i = s[e]) == null ? {} : i
	};
}
function ar(e = {}) {
	var t, n, r;
	let i = (t = Qn[(n = e.lang) == null ? "" : n]) == null ? Qn.en : t, a = {
		id: "00000000-0000-4000-8000-0000000c0de0",
		email: null,
		name: "",
		avatar_url: ""
	}, o = {
		id: "u_priya",
		name: "Priya Raman",
		avatar_url: ""
	}, s = (r = e.latency) == null ? 120 : r, c = null, l = () => {
		var t;
		return e.bot === void 0 ? rr((t = c == null ? void 0 : c.bot) == null ? $n : t) : e.bot;
	}, u = /* @__PURE__ */ new Set(), d = (e, t) => {
		let n = setTimeout(() => {
			u.delete(n), t();
		}, e);
		u.add(n);
	}, f = (e) => (/* @__PURE__ */ new Date(Date.now() - e * 6e4)).toISOString(), p = (e) => btoa(JSON.stringify(e)).replace(/=+$/, "").replace(/\+/g, "-").replace(/\//g, "_"), m = () => `${p({
		alg: "HS256",
		typ: "JWT"
	})}.${p({
		purpose: "widget_ws",
		sub: a.id,
		wid: Xn,
		exp: Date.now() / 1e3 + 300
	})}.mock`, h = 0, g = () => `${((++h).toString(16).padStart(4, "0") + Math.random().toString(16).slice(2, 10)).slice(0, 8)}-0000-4000-8000-${Date.now().toString(16).slice(-12).padStart(12, "0")}`, _ = !1, v = 0, y = 0, b = () => _ ? {
		status: "verified",
		email: null,
		sent_at: null,
		resend_at: null
	} : a.email ? {
		status: "unverified",
		email: a.email,
		sent_at: v ? new Date(v).toISOString() : null,
		resend_at: new Date(Math.max(Date.now(), v + 6e4)).toISOString()
	} : {
		status: "none",
		email: null,
		sent_at: null,
		resend_at: null
	}, x = {}, S = (e) => Array.isArray(e) ? e.map((e) => x[String(e)]).filter(Boolean) : [];
	function C(e, t, n, r = 0, i = "") {
		return {
			id: g(),
			ticket_id: e,
			kind: "reply",
			direction: t,
			author: t === "inbound" ? {
				type: "contact",
				user: null,
				contact: a
			} : {
				type: "user",
				user: o,
				contact: null
			},
			body_html: i,
			body_text: n,
			attachments: [],
			created_at: f(r),
			ai: !1,
			ai_action: null,
			ai_rating: null
		};
	}
	function w(e, t, n = [], r = null, i = 0) {
		let a = t.replace(/\s*\[\d+\]/g, ""), o = (e) => e.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;"), s = a.split(/\n{2,}/).map((e) => `<p>${o(e).replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>")}</p>`).join("") + (n.length ? `<ul>${n.map((e) => `<li><a href="${e.url}">${o(e.title)}</a></li>`).join("")}</ul>` : "");
		return {
			...C(e, "outbound", a.replace(/\*\*/g, ""), i, s),
			author: {
				type: "system",
				user: null,
				contact: null,
				bot: l()
			},
			ai: !0,
			ai_action: r ? {
				...r,
				id: g(),
				status: "pending"
			} : null
		};
	}
	let T = [], E = {}, D = g();
	if (e.seed === "preview") {
		let e = C(D, "inbound", "Hi! Can I still change where my order ships?", 3), t = w(D, "Yes, as long as it hasn't shipped yet [1]. Tell me the order number and the new address, and I'll take care of it.", [{
			title: "Changing a delivery address",
			url: `${Zn}/change-address`
		}], null, 2.8), n = C(D, "inbound", Z.question, 1);
		T.push({
			id: D,
			subject: "Changing my delivery address",
			status: "open",
			last_message_preview: Z.question,
			last_message_at: n.created_at
		}), E[D] = [
			e,
			t,
			n
		];
	} else if (e.seed !== "empty") {
		let t = g();
		if (T.push({
			id: t,
			subject: i.subject,
			status: "solved",
			last_message_preview: i.a2,
			last_message_at: f(1560)
		}), E[t] = [
			C(t, "inbound", i.q1, 1620),
			C(t, "outbound", "", 1590, i.a1),
			C(t, "inbound", i.q2, 1572),
			C(t, "outbound", i.a2, 1560)
		], e.seed === "history") {
			let e = 1440, t = [
				[
					"A page is missing from my notebook",
					"open",
					"Could you check page 12? It came out blank.",
					120
				],
				[
					"Invoice with our VAT number",
					"pending",
					"Here is our VAT number: GB123456789.",
					3 * e
				],
				[
					"Changing the email on my account",
					"solved",
					"All set, thanks!",
					12 * e
				],
				[
					"Refund for a returned order",
					"closed",
					"The refund is on its way.",
					45 * e
				],
				[
					"Discount for 20 seats",
					"solved",
					"Great, we'll go with the yearly plan.",
					80 * e
				],
				[
					"Can't upload a cover image",
					"closed",
					"It works now, thank you.",
					140 * e
				]
			];
			for (let [e, n, r, i] of t) {
				let t = g();
				T.push({
					id: t,
					subject: e,
					status: n,
					last_message_preview: r,
					last_message_at: f(i)
				}), E[t] = [C(t, "inbound", r, i)];
			}
			T.sort((e, t) => Date.parse(t.last_message_at) - Date.parse(e.last_message_at));
		}
	}
	let O = [], k = (e, t) => {
		var n;
		for (let r of O) ((n = r.handlers[e]) == null ? [] : n).forEach((e) => e(t));
	}, A = (e, t) => k("event", {
		id: g(),
		seq: h,
		type: e,
		data: {
			ticket_id: t.ticket_id,
			message: t
		},
		topics: []
	}), j = (e, t) => k("live", {
		type: e,
		data: t
	}), M = (e) => T.find((t) => t.id === e);
	function N(e) {
		var t, n;
		((n = E[t = e.ticket_id]) == null ? E[t] = [] : n).push(e);
		let r = M(e.ticket_id);
		r && (r.last_message_at = e.created_at, r.last_message_preview = e.body_text.slice(0, 140)), A("message.created", e);
	}
	function P(e, t, n = {}) {
		var r, i, a, o;
		let s = g(), c = (r = n.delay) == null ? 700 : r;
		d(c, () => j("ai.reply.started", {
			reply_id: s,
			ticket_id: e,
			bot: l()
		})), n.tool && (c += 500, d(c, () => j("ai.reply.tool", {
			reply_id: s,
			ticket_id: e,
			tool: n.tool,
			status: "running"
		})), c += 1300, d(c, () => j("ai.reply.tool", {
			reply_id: s,
			ticket_id: e,
			tool: n.tool,
			status: "done"
		}))), c += 400;
		let u = (i = t.match(/\S+\s*/g)) == null ? [] : i;
		for (let t = 0; t < u.length;) {
			let n = 1 + t * 7 % 3, r = u.slice(t, t + n).join("");
			t += n, c += 45 + t * 13 % 60, d(c, () => j("ai.reply.delta", {
				reply_id: s,
				ticket_id: e,
				text: r
			}));
		}
		c += 250;
		let f = w(e, t, (a = n.sources) == null ? [] : a, (o = n.action) == null ? null : o);
		d(c, () => {
			var t, r;
			if (j("ai.reply.ended", {
				reply_id: s,
				ticket_id: e,
				message_id: f.id,
				handoff: !!n.handoff,
				action_id: (t = (r = f.ai_action) == null ? void 0 : r.id) == null ? null : t
			}), n.handoff) {
				let t = M(e);
				t && (t.ai_handoff = !0);
			}
		}), d(c + 120, () => N(f)), n.handoff && F(e, c + 3500);
	}
	function F(e, t = 1500) {
		d(t, () => k("typing", {
			ticket_id: e,
			user: {
				id: o.id,
				name: "Priya"
			}
		})), d(t + 2600, () => N(C(e, "outbound", i.human)));
	}
	function ee(e, t) {
		var n;
		let r = M(e);
		!r || r.ai_handoff || (n = E[e]) != null && n.some((e) => e.author.type === "user") || (/person|human|someone|agent|real/i.test(t) ? P(e, "Of course. I've asked the team to join; a person will reply right here.", { handoff: !0 }) : /return|refund/i.test(t) ? P(e, "You can start a return from this page: https://margin.opendeskhelp.com/a/returns/start-a-return?from=chat. Pick the items, print the label and drop the parcel at any post office. If anything goes wrong, write to returns@margin.test.", { tool: "Knowledge search" }) : /order|address|deliver|ship|#\d+/i.test(t) ? /#?\d{4}|street|road|avenue/i.test(t) ? P(e, Z.lookup, {
			tool: "Order lookup",
			action: Z.action,
			delay: 900
		}) : P(e, "Happy to help with that. What's your order number, and where should it go?", { tool: "Order lookup" }) : /sso|sign|log ?in|saml|ログイン|サインイン|تسجيل/i.test(t) ? P(e, i.aiSso, {
			tool: "Knowledge search",
			sources: [{
				title: i.s1,
				url: `${Zn}/saml-sso`
			}, {
				title: i.s2,
				url: `${Zn}/rotate-sso-certificate`
			}]
		}) : P(e, "Thanks for the message! I can look up **orders**, change a delivery address, or point you to the right guide [1]. What do you need?", { sources: [{
			title: "Getting started with Margin",
			url: `${Zn}/getting-started`
		}] }));
	}
	let te = typeof location > "u" ? new URLSearchParams() : new URLSearchParams(location.search), ne = () => te.get("od_bot") !== "0", I = [
		"Thanks for reaching out! Let me take a look at that for you.",
		"Good question. You can find that under Settings → Workspace. Want me to walk you through it?",
		"I've passed this on to our engineers and will update you here as soon as I hear back."
	], L = 0;
	function re(e) {
		d(900, () => k("typing", {
			ticket_id: e,
			user: {
				id: o.id,
				name: "Priya"
			}
		})), d(3200, () => k("typing", {
			ticket_id: e,
			user: {
				id: o.id,
				name: "Priya"
			}
		})), d(4600, () => N(C(e, "outbound", I[L++ % I.length])));
	}
	let R = null, z = (e, t = 200) => new Response(t === 204 ? null : JSON.stringify(e), {
		status: t,
		headers: { "content-type": "application/json" }
	}), ie = () => z({
		status: 404,
		title: "Not found",
		code: "not_found"
	}, 404), ae = async (t, n) => {
		var r;
		await new Promise((e) => setTimeout(e, s));
		let i = new URL(t, typeof location > "u" ? "https://mock.invalid" : location.href), o = i.pathname, l = ((r = n.method) == null ? "GET" : r).toUpperCase(), u = typeof n.body == "string" ? JSON.parse(n.body) : {};
		if (o === "/v1/widget/config") {
			var p, h;
			return c = ((p = e.config) == null ? ((e) => ir(e, te)) : p)((h = i.searchParams.get("key")) == null ? "" : h), z(c);
		}
		if (o === "/v1/widget/session") return typeof u.email == "string" && (a.email = u.email), typeof u.name == "string" && (a.name = u.name), z({
			email_collected: !!a.email,
			visitor_token: "od_vis_mock",
			contact: { ...a },
			ws_token: m(),
			gateway_url: "wss://mock.invalid/socket/widget",
			verification: b()
		});
		if (o === "/v1/widget/verification" && l === "POST") {
			let e = b();
			return e.status !== "unverified" || e.sent_at && u.resend !== !0 ? z(e) : e.resend_at && Date.parse(e.resend_at) > Date.now() ? z({
				status: 429,
				title: "Too Many Requests",
				code: "verification_too_soon",
				detail: "A verification email was sent a moment ago."
			}, 429) : (v = Date.now(), y++, z(b()));
		}
		if (o === "/v1/widget/conversations" && l === "GET") return z({
			data: T,
			next_cursor: null
		});
		if (o === "/v1/widget/conversations" && l === "POST") {
			var _;
			if (u.topic_id !== void 0 && (typeof u.topic_id != "string" || !/^[A-Za-z0-9_-]{1,40}$/.test(u.topic_id))) return z({
				status: 422,
				title: "Unprocessable Entity",
				code: "validation_failed",
				detail: "topic_id is not a topic of this widget"
			}, 422);
			R = typeof u.topic_id == "string" ? u.topic_id : null;
			let e = g(), t = String((_ = u.body) == null ? "" : _), n = {
				id: e,
				subject: t.slice(0, 60) || "New conversation",
				status: "open",
				last_message_preview: t,
				last_message_at: f(0)
			};
			T.unshift(n);
			let r = {
				...C(e, "inbound", t),
				attachments: S(u.attachment_ids)
			};
			return E[e] = [r], ne() ? ee(e, t) : re(e), z({
				conversation: n,
				message: r
			}, 201);
		}
		let w = /^\/v1\/widget\/conversations\/([^/]+)\/typing$/.exec(o);
		if (w && l === "POST") return M(w[1]) ? z(null, 204) : ie();
		if (w = /^\/v1\/widget\/conversations\/([^/]+)\/handoff$/.exec(o), w && l === "POST") {
			let e = M(w[1]);
			return e ? (e.ai_handoff || (e.ai_handoff = !0, F(e.id)), z(null, 204)) : ie();
		}
		if (w = /^\/v1\/widget\/conversations\/([^/]+)\/actions\/([^/]+)$/.exec(o), w && l === "POST") {
			var D;
			let [, e, t] = w, n = (D = E[e]) == null ? void 0 : D.find((e) => {
				var n;
				return ((n = e.ai_action) == null ? void 0 : n.id) === t;
			});
			if (!(n != null && n.ai_action)) return ie();
			if (n.ai_action.status !== "pending") return z({
				status: 409,
				title: "Conflict",
				code: "action_not_pending"
			}, 409);
			let r = u.decision === "confirm";
			return n.ai_action = {
				...n.ai_action,
				status: r ? "confirmed" : "declined"
			}, d(300, () => A("message.updated", n)), P(e, r ? Z.confirmed : Z.declined, r ? {
				tool: "Orders",
				delay: 500
			} : { delay: 500 }), z(null, 204);
		}
		if (w = /^\/v1\/widget\/conversations\/([^/]+)\/messages\/([^/]+)\/rating$/.exec(o), w && l === "POST") {
			var O;
			let e = (O = E[w[1]]) == null ? void 0 : O.find((e) => e.id === w[2] && e.ai);
			return e ? (e.ai_rating = u.rating === "up" || u.rating === "down" ? u.rating : null, d(200, () => A("message.updated", e)), z(null, 204)) : ie();
		}
		if (w = /^\/v1\/widget\/conversations\/([^/]+)\/messages$/.exec(o), w) {
			var k, j, N, I, L;
			let e = w[1];
			if (l === "GET") return z({
				data: (k = E[e]) == null ? [] : k,
				next_cursor: null
			});
			let t = String((j = u.body) == null ? "" : j), n = {
				...C(e, "inbound", t),
				attachments: S(u.attachment_ids)
			};
			for (let t of (N = E[e]) == null ? [] : N) ((I = t.ai_action) == null ? void 0 : I.status) === "pending" && (t.ai_action = {
				...t.ai_action,
				status: "expired"
			}, d(150, () => A("message.updated", t)));
			((L = E[e]) == null ? E[e] = [] : L).push(n);
			let r = M(e);
			return r && (r.last_message_at = n.created_at, r.last_message_preview = t), r && !r.ai_handoff && ne() && !E[e].some((e) => e.author.type === "user") ? ee(e, t) : re(e), z(n, 201);
		}
		if (o === "/v1/widget/attachments" && n.body instanceof FormData) {
			let e = n.body.get("file"), t = {
				id: g(),
				filename: e.name,
				content_type: e.type,
				size_bytes: e.size,
				inline: !1,
				url: URL.createObjectURL(e)
			};
			return x[t.id] = t, z(t, 201);
		}
		return ie();
	}, oe = () => {
		let e = [];
		return {
			connect: () => d(50, () => e.forEach((e) => e())),
			disconnect: () => {
				O.length = 0;
			},
			onOpen: (t) => e.push(t),
			onError: () => {},
			onClose: () => {},
			channel(e) {
				let t = {
					topic: e,
					handlers: {}
				};
				O.push(t);
				let n = { receive: (e, t) => (e === "ok" && d(30, () => t({})), n) };
				return {
					join: () => n,
					on: (e, n) => {
						var r, i;
						return ((i = (r = t.handlers)[e]) == null ? r[e] = [] : i).push(n), 0;
					},
					push: () => n,
					leave: () => {
						let e = O.indexOf(t);
						e >= 0 && O.splice(e, 1);
					}
				};
			}
		};
	}, se = !1;
	return {
		get lastTopic() {
			return R;
		},
		fetch: ae,
		socket: oe,
		showcaseId: D,
		takeBack() {
			let e = [...T].sort((e, t) => Date.parse(t.last_message_at) - Date.parse(e.last_message_at))[0], t = e ? E[e.id] : void 0, n = t ? t.map((e) => e.direction).lastIndexOf("outbound") : -1;
			if (!e || !t || n < 0) return !1;
			let [r] = t.splice(n, 1), i = t[t.length - 1];
			return e.last_message_preview = i ? i.body_text.slice(0, 140) : "", k("event", {
				id: g(),
				seq: h,
				type: "message.withdrawn",
				data: {
					ticket_id: e.id,
					message_id: r.id
				},
				topics: []
			}), !0;
		},
		get verificationLinks() {
			return y;
		},
		verify(e = !1) {
			if (_ || !a.email) return !1;
			let t = {
				contact_id: a.id,
				verification: {
					status: "verified",
					via: "email",
					verified_at: (/* @__PURE__ */ new Date()).toISOString()
				},
				merged: e
			};
			return e ? (Object.assign(a, {
				id: g(),
				email: null,
				name: ""
			}), v = 0, T.length = 0) : _ = !0, k("event", {
				id: g(),
				seq: h,
				type: "contact.verified",
				data: t,
				topics: []
			}), !0;
		},
		playShowcase() {
			se || (se = !0, P(D, Z.lookup, {
				tool: "Order lookup",
				action: Z.action,
				delay: 500
			}));
		},
		dispose() {
			u.forEach(clearTimeout), u.clear(), O.length = 0;
		}
	};
}
// widget/src/styles.ts
var or = "\n  --bg: #ffffff; --bg-2: #f4f4f5; --bg-3: #fafafa; --line: #e7e7e9; --line-2: #d6d6d9;\n  --fg: #0a0a0a; --fg-2: #525252; --fg-3: #737373; --fg-4: #a3a3a3;\n  --accent: var(--brand, #0a0a0a); --accent-fg: var(--brand-fg, #ffffff);\n  --ai: #6d4bd8; --ai-soft: #f4f0ff; --ai-line: #e4dcff;\n  --ok: #15803d; --ok-soft: #ecfdf3; --danger: #dc2626; --danger-soft: #fef2f2;\n  --warn: color-mix(in srgb, #d48806 82%, var(--fg)); --warn-soft: color-mix(in srgb, #d48806 8%, var(--bg)); --warn-line: color-mix(in srgb, #d48806 20%, var(--bg));\n  --shadow: 0 0 0 1px rgb(10 10 10 / .06), 0 12px 28px -8px rgb(10 10 10 / .18), 0 32px 64px -20px rgb(10 10 10 / .24);\n  --l-shadow: 0 0 0 1px rgb(255 255 255 / .08) inset, 0 8px 20px -6px rgb(0 0 0 / .3), 0 2px 4px rgb(0 0 0 / .08);\n  --ring: color-mix(in srgb, var(--fg) 8%, transparent);\n  color-scheme: light;\n", sr = "\n  --bg: #161616; --bg-2: #242426; --bg-3: #1c1c1d; --line: #2c2c2f; --line-2: #3a3a3e;\n  --fg: #fafafa; --fg-2: #c4c4c6; --fg-3: #8d8d92; --fg-4: #5e5e63;\n  --accent: var(--brand, #fafafa); --accent-fg: var(--brand-fg, #0a0a0a);\n  --ai: #b9a3ff; --ai-soft: #231d33; --ai-line: #372d52;\n  --ok: #4ade80; --ok-soft: #12261a; --danger: #f87171; --danger-soft: #2a1515;\n  --warn: color-mix(in srgb, #f5b53d 82%, var(--fg)); --warn-soft: color-mix(in srgb, #f5b53d 9%, var(--bg)); --warn-line: color-mix(in srgb, #f5b53d 18%, var(--bg));\n  --shadow: 0 0 0 1px rgb(255 255 255 / .08), 0 12px 28px -8px rgb(0 0 0 / .6), 0 32px 64px -20px rgb(0 0 0 / .7);\n  --l-shadow: 0 0 0 1px rgb(255 255 255 / .14), 0 8px 20px -6px rgb(0 0 0 / .6);\n  --ring: color-mix(in srgb, var(--fg) 12%, transparent);\n  color-scheme: dark;\n", cr = `
:host { all: initial; }
.root {
  ${or}
  --ease: cubic-bezier(.16, 1, .3, 1);
  --font: system-ui, -apple-system, "Segoe UI", Roboto, "Helvetica Neue", Arial, "Hiragino Sans", "Hiragino Kaku Gothic ProN", "Yu Gothic UI", Meiryo, "PingFang SC", "Microsoft YaHei", "Apple SD Gothic Neo", "Malgun Gothic", "Noto Sans CJK SC", "Noto Sans CJK JP", "Noto Sans CJK KR", "Segoe UI Arabic", "Geeza Pro", "Noto Sans Arabic", sans-serif;
  --mono: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
  --gap-launcher: calc(var(--oy, 20px) + 66px);
  font-family: var(--font); font-size: 14px; line-height: 20px; color: var(--fg); -webkit-font-smoothing: antialiased;
}
.root[data-theme="dark"] { ${sr} }
@media (prefers-color-scheme: dark) { .root[data-theme="auto"] { ${sr} } }
* { box-sizing: border-box; margin: 0; padding: 0; }
button, textarea, input { font: inherit; color: inherit; }
button { cursor: pointer; background: none; border: 0; }
:focus { outline: none; }
:focus-visible { outline: 2px solid color-mix(in srgb, var(--fg) 30%, transparent); outline-offset: 2px; }
textarea:focus-visible, input:focus-visible { outline: none; }
img { display: block; }

/* Launcher: icon, or a pill with the icon and a label. */
.launcher {
  position: fixed; right: var(--ox, 20px); bottom: var(--oy, 20px); z-index: 1;
  height: 54px; min-width: 54px; padding: 0 15px; border-radius: var(--r-launcher, 16px);
  background: var(--accent); color: var(--accent-fg); display: flex; align-items: center; justify-content: center; gap: 0;
  box-shadow: var(--l-shadow); pointer-events: auto;
  transition: transform .2s var(--ease), box-shadow .2s, padding .22s var(--ease), gap .22s var(--ease);
  animation: launcher-in .24s var(--ease) both;
}
.pos-left .launcher { right: auto; left: var(--ox, 20px); }
.launcher:hover { transform: translateY(-1px) scale(1.03); }
.launcher:active { transform: scale(.95); transition-duration: .08s; }
.launcher.pill { height: 48px; padding: 0 18px 0 15px; gap: 8px; }
.launcher.pill[aria-expanded="true"] { padding: 0 14px; gap: 0; }
.l-ic { position: relative; width: 24px; height: 24px; flex: none; }
.pill .l-ic { width: 20px; height: 20px; }
.l-ic .ic { position: absolute; inset: 0; display: grid; place-items: center; transition: transform .22s var(--ease), opacity .15s; }
.l-ic img { width: 100%; height: 100%; object-fit: cover; border-radius: 5px; }
.launcher .ic-x { opacity: 0; transform: rotate(-60deg) scale(.6); }
.launcher[aria-expanded="true"] .ic-open { opacity: 0; transform: rotate(60deg) scale(.6); }
.launcher[aria-expanded="true"] .ic-x { opacity: 1; transform: none; }
.l-label { display: block; max-width: 220px; overflow: hidden; white-space: nowrap; font-size: 14px; font-weight: 600; letter-spacing: -.01em; transition: max-width .22s var(--ease), opacity .15s; }
.launcher[aria-expanded="true"] .l-label { max-width: 0; opacity: 0; }
@keyframes launcher-in { from { opacity: 0; transform: translateY(8px) scale(.9); } to { opacity: 1; transform: none; } }
.badge {
  position: absolute; top: -5px; right: -5px; min-width: 20px; height: 20px; padding: 0 6px; border-radius: 999px;
  background: var(--danger); color: #fff; font-size: 11px; font-weight: 600; line-height: 20px; text-align: center;
  font-variant-numeric: tabular-nums; box-shadow: 0 0 0 2px var(--bg); animation: pop .24s var(--ease) both;
}
.pos-left .badge { right: auto; left: -5px; }
@keyframes pop { 0% { transform: scale(.5); opacity: 0; } 60% { transform: scale(1.12); opacity: 1; } 100% { transform: none; } }

/* Teaser: the team's latest unread reply above the closed launcher. */
.teaser {
  position: fixed; right: var(--ox, 20px); bottom: var(--gap-launcher); width: 280px; max-width: calc(100vw - 2 * var(--ox, 20px));
  display: flex; align-items: flex-start; pointer-events: auto; background: var(--bg); color: var(--fg);
  border-radius: var(--r-card, 10px); box-shadow: var(--shadow); animation: rise .22s var(--ease) both;
}
.pos-left .teaser { right: auto; left: var(--ox, 20px); }
.teaser-main { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; padding: 12px 4px 12px 14px; text-align: start; border-radius: inherit; }
.teaser-who { font-size: 12px; font-weight: 600; color: var(--fg-2); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.teaser-text { font-size: 13px; line-height: 18px; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; overflow-wrap: anywhere; }
.teaser-x { flex: none; width: 28px; height: 28px; margin: 6px 6px 0 0; display: grid; place-items: center; border-radius: var(--r-ctl, 8px); color: var(--fg-4); transition: background .12s, color .12s; }
.teaser-x:hover { background: var(--bg-3); color: var(--fg); }

/* Panel: rises from the launcher's corner, eases out on close. */
.panel {
  position: fixed; right: var(--ox, 20px); bottom: var(--gap-launcher); width: 384px;
  height: min(640px, calc(100vh - var(--gap-launcher) - 24px));
  display: flex; flex-direction: column; overflow: hidden; pointer-events: auto;
  background: var(--bg); border-radius: var(--r-panel, 16px); box-shadow: var(--shadow);
  transform-origin: bottom right; animation: panel-in .24s var(--ease) both;
}
.pos-left .panel { right: auto; left: var(--ox, 20px); transform-origin: bottom left; }
.preview .panel { height: min(640px, calc(100% - var(--gap-launcher) - 16px)); max-width: calc(100% - 2 * var(--ox, 20px)); }
.panel.leaving { animation: panel-out .16s cubic-bezier(.4, 0, 1, 1) both; pointer-events: none; }
@keyframes panel-in { from { opacity: 0; transform: translateY(12px) scale(.96); } to { opacity: 1; transform: none; } }
@keyframes panel-out { from { opacity: 1; transform: none; } to { opacity: 0; transform: translateY(8px) scale(.98); } }
@media (max-width: 479px) {
  .root:not(.preview) .panel { inset: 0; width: auto; height: 100%; border-radius: 0; transform-origin: bottom center; }
  .root:not(.preview) .launcher.hide-mobile { display: none; }
}

/* Headers */
.head { padding: 12px 12px 11px; display: flex; align-items: center; gap: 10px; border-bottom: 1px solid var(--line); background: var(--bg); flex: none; }
.head.home {
  --head-bg: var(--bg-3);
  padding: 16px 16px 20px; flex-direction: column; align-items: stretch; gap: 0;
  background: linear-gradient(180deg, color-mix(in srgb, var(--accent) 7%, var(--bg-3)) 0%, var(--bg-3) 100%);
}
.head-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.head-main { flex: 1; min-width: 0; }
.ws { display: flex; align-items: center; gap: 9px; min-width: 0; font-size: 13.5px; font-weight: 600; letter-spacing: -.01em; }
.ws-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ws-glyph { width: 26px; height: 26px; flex: none; border-radius: var(--r-av, 6px); overflow: hidden; background: var(--accent); color: var(--accent-fg); display: grid; place-items: center; font-size: 12px; font-weight: 700; }
.ws-glyph img { width: 100%; height: 100%; object-fit: cover; }
.greet { margin-top: 18px; font-size: 22px; line-height: 28px; font-weight: 600; letter-spacing: -.025em; white-space: pre-line; animation: rise .22s .03s var(--ease) both; }
.sub-row { margin-top: 8px; display: flex; align-items: center; gap: 8px; animation: rise .22s .06s var(--ease) both; }
.sub { color: var(--fg-3); font-size: 13px; line-height: 18px; }
.title { font-size: 14px; font-weight: 600; letter-spacing: -.01em; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.title-sub { font-size: 12px; color: var(--fg-3); margin-top: 1px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.icon-btn { width: 30px; height: 30px; flex: none; border-radius: var(--r-ctl, 8px); display: grid; place-items: center; color: var(--fg-3); transition: background .12s, color .12s, transform .12s; }
.icon-btn:hover { background: var(--bg-2); color: var(--fg); }
.icon-btn:active { transform: scale(.92); }
.icon-btn:disabled { opacity: .4; cursor: default; background: none; }

/* Avatars */
.av { width: 18px; height: 18px; flex: none; border-radius: var(--r-av, 6px); background: var(--bg-2); color: var(--fg-2); font-size: 8.5px; font-weight: 600; display: grid; place-items: center; overflow: hidden; }
.av img { width: 100%; height: 100%; object-fit: cover; }
/* A bot's look draws its own shape; an uploaded picture is a circle. */
.bot-av { background: transparent; overflow: visible; }
.bot-av.is-pic { border-radius: 50%; overflow: hidden; background: var(--ai-soft); }
.face { display: block; width: 100%; height: 100%; }
.stack { display: inline-flex; align-items: center; flex: none; }
.stack .av { box-shadow: 0 0 0 2px var(--head-bg, var(--bg)); }
.stack .av + .av { margin-inline-start: -7px; }
.stack .bot-av:not(.is-pic) { box-shadow: none; }
.stack .bot-av:not(.is-pic) + .av { margin-inline-start: 1px; }

/* Home */
.body { position: relative; flex: 1; min-height: 0; overflow-y: auto; overscroll-behavior: contain; scrollbar-width: thin; }
.home-body { padding: 16px; display: flex; flex-direction: column; gap: 12px; }
.card { border: 1px solid var(--line); border-radius: var(--r-card, 10px); background: var(--bg); overflow: hidden; animation: rise .22s .06s var(--ease) both; }
.card-h { padding: 12px 14px 6px; font-size: 11px; font-weight: 600; letter-spacing: .06em; text-transform: uppercase; color: var(--fg-4); }
.conv { width: 100%; display: flex; gap: 10px; align-items: flex-start; padding: 10px 14px; text-align: start; border-top: 1px solid var(--line); transition: background .12s; }
.card-h + .conv { border-top: 0; }
.conv:hover { background: var(--bg-3); }
.conv-main { flex: 1; min-width: 0; }
.conv-top { display: flex; justify-content: space-between; gap: 8px; }
.conv-subject { font-size: 13px; font-weight: 500; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.conv-subject.unread { font-weight: 650; }
.conv-prev { display: block; font-size: 12.5px; color: var(--fg-3); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; margin-top: 1px; }
.time { font-family: var(--mono); font-size: 10.5px; color: var(--fg-4); flex: none; }
.dot { width: 7px; height: 7px; border-radius: 99px; margin-top: 6px; flex: none; background: var(--line-2); }
.dot.open { background: var(--accent); }
.primary {
  display: flex; align-items: center; justify-content: center; gap: 8px; height: 40px; border-radius: var(--r-ctl, 8px); width: 100%;
  background: var(--accent); color: var(--accent-fg); font-size: 13.5px; font-weight: 500; transition: opacity .12s, transform .12s, box-shadow .15s;
}
.primary:hover { opacity: .92; }
.primary:active { transform: scale(.985); }
.primary:disabled { opacity: .5; cursor: default; }
.primary.start { height: 44px; justify-content: space-between; padding: 0 16px; box-shadow: 0 1px 2px rgb(0 0 0 / .08); animation: rise .2s var(--ease) both; }
.start-ic { display: grid; place-items: center; transition: transform .18s var(--ease); }
.start:hover .start-ic { transform: translateX(2px); }
[dir="rtl"] .start:hover .start-ic { transform: translateX(-2px); }
.suggest { display: flex; flex-wrap: wrap; gap: 6px; }
.sugg {
  min-height: 32px; padding: 6px 12px; border-radius: var(--r-ctl, 8px); border: 1px solid var(--line); background: var(--bg);
  font-size: 13px; line-height: 18px; text-align: start; color: var(--fg);
  transition: border-color .12s, background .12s, transform .12s var(--ease), box-shadow .12s;
  animation: rise .2s calc(var(--i, 0) * 30ms + 40ms) var(--ease) both;
}
.sugg:hover { border-color: var(--line-2); background: var(--bg-3); transform: translateY(-1px); box-shadow: 0 2px 6px -2px rgb(0 0 0 / .08); }
.sugg:active { transform: scale(.97); transition-duration: .06s; }
.sugg:disabled { opacity: .5; cursor: default; transform: none; }
.link-row { display: flex; align-items: center; justify-content: space-between; padding: 12px 14px; font-size: 13px; font-weight: 500; color: var(--fg); text-decoration: none; transition: background .12s; }
.link-row:hover { background: var(--bg-3); }
.link-row svg { color: var(--fg-3); transition: transform .16s var(--ease); }
.link-row:hover svg { transform: translate(1px, -1px); }
/* "See older conversations" under the home screen's list, and "Back" under the full one. */
.link-row.more { width: 100%; border-top: 1px solid var(--line); color: var(--fg-2); text-align: start; }

/* Topics: one list of rows, on the home screen and before a new conversation's first message. */
.topics { display: flex; flex-direction: column; }
.topic {
  width: 100%; min-height: 42px; display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 10px 14px;
  text-align: start; font-size: 13.5px; line-height: 19px; font-weight: 500; color: var(--fg); border-top: 1px solid var(--line);
  transition: background .12s, color .12s; animation: rise .2s calc(var(--i, 0) * 25ms + 30ms) var(--ease) both;
}
.topic:first-child { border-top: 0; }
.card-h + .topics .topic:first-child { border-top: 0; }
.topic:hover { background: var(--bg-3); }
.topic:focus-visible { outline-offset: -2px; border-radius: var(--r-card, 10px); }
.topic:active { background: var(--bg-2); }
.topic:disabled { opacity: .5; cursor: default; background: none; }
.topic-ic { display: grid; place-items: center; color: var(--fg-4); flex: none; transition: transform .16s var(--ease), color .12s; }
.topic:hover .topic-ic, .topic:focus-visible .topic-ic { color: var(--fg-2); transform: translateX(2px); }
[dir="rtl"] .topic:hover .topic-ic, [dir="rtl"] .topic:focus-visible .topic-ic { transform: translateX(-2px); }
.picker { padding: 18px 14px 12px; display: flex; flex-direction: column; animation: rise .22s var(--ease) both; }
.picker b { font-size: 15px; line-height: 21px; font-weight: 600; letter-spacing: -.015em; }
.picker p { margin: 2px 0 12px; font-size: 12.5px; line-height: 18px; color: var(--fg-3); }
.queued { padding-bottom: 0; }
.topic-row { display: flex; justify-content: center; padding: 14px 14px 0; }
.topic-chip {
  display: inline-flex; align-items: center; gap: 4px; max-width: 100%; height: 26px; padding: 0 4px 0 10px; border-radius: 999px;
  background: color-mix(in srgb, var(--accent) 10%, var(--bg)); color: var(--fg); border: 1px solid color-mix(in srgb, var(--accent) 22%, var(--bg));
  font-size: 12px; font-weight: 500; animation: pop .22s var(--ease) both;
}
.topic-chip span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.topic-chip button { width: 20px; height: 20px; flex: none; display: grid; place-items: center; border-radius: 999px; color: var(--fg-3); transition: background .12s, color .12s; }
.topic-chip button:hover { background: color-mix(in srgb, var(--fg) 8%, transparent); color: var(--fg); }

/* Closed: the offline message, on the home screen and above the composer. */
.away { display: flex; align-items: flex-start; gap: 10px; padding: 11px 12px; border-radius: var(--r-card, 10px); background: var(--warn-soft); border: 1px solid var(--warn-line); animation: rise .2s var(--ease) both; }
.away-ic { width: 26px; height: 26px; flex: none; display: grid; place-items: center; border-radius: 999px; background: var(--bg); color: var(--warn); box-shadow: 0 0 0 1px var(--warn-line); }
.away-text { font-size: 12.5px; line-height: 18px; color: var(--fg-2); white-space: pre-line; overflow-wrap: anywhere; align-self: center; }
.away.bar { margin: 0 12px; padding: 7px 10px; gap: 8px; align-items: center; border-radius: var(--r-ctl, 8px); animation: none; }
.away.bar .away-ic { width: 20px; height: 20px; }
.away.bar .away-text { font-size: 12px; line-height: 17px; white-space: normal; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.away.bar + .composer { padding-top: 8px; }

/* Thread */
.body-inner { min-height: 100%; display: flex; flex-direction: column; }
.thread { padding: 16px 14px 8px; display: flex; flex-direction: column; gap: 2px; }
.day { align-self: center; font-family: var(--mono); font-size: 10.5px; color: var(--fg-4); margin: 10px 0 6px; }
.row { display: flex; flex-direction: column; max-width: 84%; animation: msg-in .2s var(--ease) both; }
.row.me { align-self: flex-end; align-items: flex-end; transform-origin: bottom right; }
.row.them { align-self: flex-start; align-items: flex-start; transform-origin: bottom left; }
[dir="rtl"] .row.me { transform-origin: bottom left; } [dir="rtl"] .row.them { transform-origin: bottom right; }
.row.no-enter { animation: none; }
.row.gap { margin-top: 12px; }
.row.gap:first-child, .day + .row.gap { margin-top: 0; }
@keyframes msg-in { from { opacity: 0; transform: translateY(6px) scale(.98); } to { opacity: 1; transform: none; } }
@keyframes rise { from { opacity: 0; transform: translateY(5px); } to { opacity: 1; transform: none; } }
.who { font-size: 11.5px; color: var(--fg-3); margin: 0 2px 4px; display: flex; align-items: center; gap: 6px; }
.who-name { font-weight: 500; color: var(--fg-2); }
.who-role { color: var(--fg-4); min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.msg { padding: 8px 12px; border-radius: var(--r-bubble, 14px); font-size: 13.5px; line-height: 19.5px; overflow-wrap: anywhere; max-width: 100%; }
.me .msg { background: var(--accent); color: var(--accent-fg); border-end-end-radius: 4px; white-space: pre-wrap; transition: opacity .15s; }
.is-pending .msg { opacity: .72; }
.them .msg { background: var(--bg-2); color: var(--fg); border-end-start-radius: 4px; }
.row.me:not(.gap) .msg { border-start-end-radius: 4px; }
.row.them:not(.gap) .msg { border-start-start-radius: 4px; }
.msg p + p, .msg p + ul, .msg p + ol, .msg ul + p, .msg ol + p, .msg pre, .msg blockquote { margin-top: 6px; }
.msg ul, .msg ol { padding-inline-start: 18px; }
.msg li + li { margin-top: 2px; }
.msg a { color: inherit; text-decoration: underline; text-underline-offset: 2px; text-decoration-color: color-mix(in srgb, currentColor 40%, transparent); }
.msg a:hover { text-decoration-color: currentColor; }
.msg code { font-family: var(--mono); font-size: 12px; padding: 0 3px; border-radius: 3px; background: color-mix(in srgb, var(--fg) 7%, transparent); }
.msg pre { font-family: var(--mono); font-size: 12px; white-space: pre-wrap; }
.msg pre code { padding: 0; background: none; }
.msg blockquote { border-inline-start: 2px solid var(--line-2); padding-inline-start: 8px; color: var(--fg-2); }
.meta { font-family: var(--mono); font-size: 10px; color: var(--fg-4); margin: 3px 4px 0; display: flex; gap: 6px; align-items: center; }
.meta.failed { color: var(--danger); font-family: var(--font); font-size: 11.5px; }
.meta button { text-decoration: underline; color: inherit; font-size: inherit; }
.files { display: flex; flex-direction: column; gap: 4px; margin-top: 4px; }
.me .files { align-items: flex-end; }
.thumb { display: block; max-width: 220px; max-height: 160px; border-radius: var(--r-card, 10px); border: 1px solid var(--line); object-fit: cover; }
.chip { display: inline-flex; align-items: center; gap: 6px; max-width: 240px; height: 30px; padding: 0 10px; border-radius: var(--r-ctl, 8px); border: 1px solid var(--line); background: var(--bg); font-size: 12px; color: var(--fg); text-decoration: none; transition: border-color .12s; }
a.chip:hover { border-color: var(--line-2); }
.chip span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.chip small { color: var(--fg-4); font-family: var(--mono); font-size: 10.5px; flex: none; }

/* The agent: violet kept to its avatar, the AI pill, tool steps and the caret. */
.ai .msg { background: var(--bg-3); border: 1px solid var(--line); }
.ai-pill { display: inline-flex; align-items: center; height: 16px; padding: 0 5px; border-radius: 4px; background: var(--ai-soft); color: var(--ai); font-size: 9.5px; font-weight: 600; letter-spacing: .04em; }
.greeting .msg { white-space: pre-line; }
.live .msg { min-width: 52px; transition: min-height .2s var(--ease); }
.live.leaving { animation: fade-out .2s ease-out forwards; }
@keyframes fade-out { to { opacity: 0; transform: translateY(-2px); } }
.typing-dots { display: inline-flex; align-items: center; height: 19.5px; color: var(--ai); }
.md.writing > p:last-child::after, .md.writing > ul:last-child > li:last-child::after, .md.writing > ol:last-child > li:last-child::after, .md.writing > blockquote:last-child::after {
  content: ""; display: inline-block; width: 2px; height: 14px; margin-inline-start: 2px; vertical-align: -2px; border-radius: 1px;
  background: var(--ai); animation: caret 1s ease-in-out infinite;
}
@keyframes caret { 0%, 100% { opacity: 1; } 50% { opacity: .25; } }
.tools { display: flex; flex-direction: column; gap: 4px; }
.tools + .md, .tools + .typing-dots { margin-top: 6px; }
.tools + .typing-dots { display: flex; }
.tool { display: flex; align-items: center; gap: 7px; font-size: 12px; line-height: 18px; color: var(--fg-3); animation: rise .18s var(--ease) both; }
.tool-ic { width: 16px; height: 16px; flex: none; display: grid; place-items: center; border-radius: 99px; color: var(--ai); background: var(--ai-soft); transition: background .2s, color .2s; }
.t-done .tool-ic { color: var(--ok); background: var(--ok-soft); }
.t-done .tool-ic svg, .t-error .tool-ic svg { animation: pop .22s var(--ease) both; }
.t-error .tool-ic { color: var(--fg-3); background: var(--bg-2); }
.t-running span:last-child {
  background: linear-gradient(90deg, var(--fg-3) 0%, var(--fg-3) 35%, var(--fg) 50%, var(--fg-3) 65%, var(--fg-3) 100%) 0 0 / 250% 100%;
  -webkit-background-clip: text; background-clip: text; -webkit-text-fill-color: transparent; animation: shimmer 1.8s linear infinite;
}
[dir="rtl"] .t-running span:last-child { animation-direction: reverse; }
@keyframes shimmer { from { background-position: 100% 0; } to { background-position: 0 0; } }
.spin { animation: spin .7s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }

/* Sources */
.sources { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 6px; }
.src {
  display: inline-flex; align-items: center; gap: 6px; max-width: 240px; height: 26px; padding: 0 10px 0 8px; border-radius: var(--r-ctl, 8px);
  border: 1px solid var(--line); background: var(--bg); color: var(--fg-2); font-size: 12px; text-decoration: none;
  transition: border-color .12s, color .12s, background .12s, transform .12s var(--ease);
}
.src svg { color: var(--ai); flex: none; }
.src span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.src:hover { border-color: var(--ai-line); color: var(--fg); background: var(--ai-soft); }
.src:active { transform: scale(.97); }

/* Action cards */
.action {
  margin-top: 6px; width: 272px; max-width: 100%; padding: 11px 12px 12px; border-radius: var(--r-card, 10px);
  border: 1px solid var(--line); background: var(--bg); box-shadow: 0 1px 2px rgb(0 0 0 / .04);
  transition: border-color .2s, background .2s; animation: rise .2s var(--ease) both;
}
.action.s-pending { border-color: var(--ai-line); box-shadow: 0 0 0 3px color-mix(in srgb, var(--ai-soft) 70%, transparent); }
.action-top { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: 20px; }
.action-tool { display: inline-flex; align-items: center; gap: 5px; min-width: 0; font-size: 11.5px; font-weight: 500; color: var(--ai); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.action-need { font-size: 11px; color: var(--fg-4); white-space: nowrap; }
.action-title { margin-top: 6px; font-size: 13.5px; line-height: 19px; font-weight: 600; letter-spacing: -.01em; overflow-wrap: anywhere; }
.action-sum { margin-top: 2px; font-size: 12.5px; line-height: 18px; color: var(--fg-2); overflow-wrap: anywhere; }
.action-btns { display: grid; grid-template-rows: 0fr; opacity: 0; transition: grid-template-rows .22s var(--ease), opacity .15s, margin-top .22s var(--ease); }
.action-btns[data-open] { grid-template-rows: 1fr; opacity: 1; margin-top: 10px; }
.action-btns > div { min-height: 0; overflow: hidden; display: flex; gap: 6px; justify-content: flex-end; }
.action-btns:not([data-open]) button { visibility: hidden; }
.btn {
  height: 30px; padding: 0 12px; border-radius: var(--r-ctl, 8px); display: inline-flex; align-items: center; justify-content: center; gap: 6px;
  font-size: 12.5px; font-weight: 500; transition: background .12s, border-color .12s, opacity .12s, transform .12s var(--ease);
}
.btn:active:not(:disabled) { transform: scale(.96); }
.btn:disabled { cursor: default; }
.btn.solid { background: var(--accent); color: var(--accent-fg); }
.btn.solid:hover:not(:disabled) { opacity: .9; }
.btn.ghost { border: 1px solid var(--line-2); color: var(--fg); }
.btn.ghost:hover:not(:disabled) { background: var(--bg-2); }
.btn:disabled:not([aria-busy="true"]) { opacity: .5; }
.pill { display: inline-flex; align-items: center; gap: 4px; height: 20px; padding: 0 8px; border-radius: 999px; font-size: 11px; font-weight: 500; white-space: nowrap; animation: pop .22s var(--ease) both; }
.p-confirmed { background: var(--ok-soft); color: var(--ok); }
.p-declined, .p-expired { background: var(--bg-2); color: var(--fg-3); }
.p-failed { background: var(--danger-soft); color: var(--danger); }

/* Ratings: quiet until hover or focus; always there on touch screens. */
.meta-row { display: flex; align-items: center; gap: 4px; min-height: 22px; margin-top: 2px; }
.meta-row .meta { margin-top: 0; }
.rate { display: inline-flex; gap: 1px; opacity: 0; transition: opacity .15s; }
.row.ai:hover .rate, .row.ai:focus-within .rate, .rate.rated { opacity: 1; }
@media (hover: none) { .rate { opacity: 1; } }
.rate-btn { width: 24px; height: 22px; display: grid; place-items: center; border-radius: 6px; color: var(--fg-4); transition: color .12s, background .12s, transform .12s var(--ease); }
.rate-btn:hover { color: var(--fg-2); background: var(--bg-2); }
.rate-btn:active { transform: scale(.88); }
.rate-btn.on { color: var(--ai); background: var(--ai-soft); }
.rate-btn.on svg { animation: pop .24s var(--ease) both; }

/* Handoff */
.offer { margin-top: 6px; display: flex; flex-direction: column; align-items: flex-start; }
.handoff {
  display: inline-flex; align-items: center; gap: 6px; height: 30px; padding: 0 11px; border-radius: var(--r-ctl, 8px);
  border: 1px solid var(--line-2); background: var(--bg); font-size: 12.5px; font-weight: 500; color: var(--fg);
  transition: background .12s, border-color .12s, opacity .12s, transform .12s; animation: rise .2s .08s var(--ease) both;
}
.handoff:hover { background: var(--bg-2); }
.handoff:active { transform: scale(.97); }
.handoff:disabled { opacity: .6; cursor: default; }
.handed { margin: 6px 14px 14px; display: flex; align-items: flex-start; gap: 10px; padding: 11px 12px; border-radius: var(--r-card, 10px); background: var(--bg-3); border: 1px solid var(--line); animation: rise .22s var(--ease) both; }
.handed-ic { width: 28px; height: 28px; flex: none; display: grid; place-items: center; border-radius: var(--r-av, 6px); background: var(--bg); border: 1px solid var(--line); color: var(--fg-2); }
.handed-text { display: flex; flex-direction: column; gap: 1px; font-size: 12px; line-height: 17px; color: var(--fg-3); }
.handed-text b { font-size: 13px; line-height: 18px; font-weight: 600; color: var(--fg); }

/* A person typing */
.typing { align-self: flex-start; display: flex; align-items: center; gap: 8px; padding: 2px 14px 12px; color: var(--fg-3); font-size: 12px; animation: rise .18s var(--ease) both; }
.typing .dots { padding: 11px 12px; border-radius: var(--r-bubble, 14px); border-end-start-radius: 4px; background: var(--bg-2); }
.dots { display: inline-flex; align-items: center; gap: 3px; }
.dots span { width: 5px; height: 5px; border-radius: 99px; background: currentColor; opacity: .35; animation: wave 1.1s infinite ease-in-out; }
.dots span:nth-child(2) { animation-delay: .14s; } .dots span:nth-child(3) { animation-delay: .28s; }
@keyframes wave { 0%, 70%, 100% { opacity: .35; transform: none; } 35% { opacity: 1; transform: translateY(-2px); } }

.jump {
  position: sticky; bottom: 10px; margin: -42px auto 10px; width: 32px; height: 32px; display: grid; place-items: center; z-index: 2;
  border-radius: 999px; background: var(--bg); color: var(--fg-2); border: 1px solid var(--line); box-shadow: 0 4px 12px -4px rgb(0 0 0 / .18);
  animation: pop .2s var(--ease) both; transition: color .12s, transform .12s;
}
.jump:hover { color: var(--fg); transform: translateY(1px); }

.empty { padding: 32px 24px; text-align: center; color: var(--fg-3); font-size: 13px; animation: rise .22s var(--ease) both; }
.empty b { display: block; color: var(--fg); font-weight: 600; font-size: 14px; margin-bottom: 4px; }
.empty .intro { white-space: pre-line; }

/* Composer: one inset field with its actions inside. */
.composer { padding: 10px 12px 12px; display: flex; flex-direction: column; gap: 6px; background: var(--bg); flex: none; }
.pending-files { display: flex; flex-wrap: wrap; gap: 6px; }
.pending-files .chip { height: 26px; animation: rise .16s var(--ease) both; }
.pending-files .chip button { color: var(--fg-3); display: grid; place-items: center; border-radius: 3px; }
.pending-files .chip button:hover { color: var(--fg); }
/* Voice: the recording bar inside the field, a pending recording above it, and the player. */
.pending-voice { display: flex; animation: rise .16s var(--ease) both; }
.pending-voice .voice { flex: 1; width: auto; padding-inline-end: 4px; }
.rec-bar { flex: 1; min-width: 0; height: 30px; display: flex; align-items: center; gap: 8px; font-size: 12.5px; animation: fade .12s ease-out; }
.rec-dot { width: 8px; height: 8px; flex: none; border-radius: 50%; background: var(--danger); animation: rec-pulse 1.2s ease-in-out infinite; }
@keyframes rec-pulse { 0%, 100% { opacity: 1; } 50% { opacity: .3; } }
.rec-time, .rec-max { font-family: var(--mono); font-variant-numeric: tabular-nums; flex: none; }
.rec-time { color: var(--fg); }
.rec-max { color: var(--fg-4); }
/* Newest bar on the right; each moves left as the next comes in. */
.rec-wave { flex: 1; min-width: 24px; height: 22px; display: flex; align-items: center; justify-content: space-between; gap: 2px; overflow: hidden; }
.rec-wave span { flex: 1; max-width: 3px; min-height: 3px; border-radius: 2px; background: var(--fg-3); transition: height .1s linear; }
.rec-track, .voice-track { flex: 1; min-width: 24px; height: 4px; border-radius: 2px; background: var(--bg-2); overflow: hidden; }
.rec-track span, .voice-track span { display: block; height: 100%; border-radius: inherit; background: var(--danger); transition: width .1s linear; }
.rec-stop { width: 30px; height: 30px; flex: none; border-radius: var(--r-ctl, 8px); display: grid; place-items: center; background: var(--danger); color: #fff; transition: transform .12s, filter .12s; }
.rec-stop:hover { filter: brightness(1.08); }
.rec-stop:active { transform: scale(.92); }
.voice { display: flex; align-items: center; gap: 8px; width: 220px; max-width: 100%; height: 36px; padding-inline: 4px 12px; border-radius: 999px; border: 1px solid var(--line); background: var(--bg); }
.voice-del { width: 28px; height: 28px; flex: none; border-radius: 50%; display: grid; place-items: center; color: var(--fg-3); transition: background .12s, color .12s; }
.voice-del:hover { background: var(--danger-soft); color: var(--danger); }
.voice-play { width: 28px; height: 28px; flex: none; border-radius: 50%; display: grid; place-items: center; background: var(--accent); color: var(--accent-fg); transition: transform .12s; }
.voice-play:active { transform: scale(.92); }
.voice-track { cursor: pointer; outline: none; }
.voice-track:focus-visible { box-shadow: 0 0 0 2px var(--accent); }
.voice-track span { background: var(--accent); }
.voice-time { font-family: var(--mono); font-size: 11px; color: var(--fg-3); font-variant-numeric: tabular-nums; flex: none; }
.voice audio { display: none; }
.cbar {
  display: flex; align-items: flex-end; gap: 4px; padding: 5px; padding-inline-start: 12px;
  border: 1px solid var(--line); border-radius: var(--r-bar, 10px); background: var(--bg);
  transition: border-color .15s, box-shadow .15s;
}
.cbar:hover { border-color: var(--line-2); }
.cbar:focus-within { border-color: var(--fg-4); box-shadow: 0 0 0 3px var(--ring); }
.cbar.off { background: var(--bg-3); }
.cbar .icon-btn { width: 30px; height: 30px; }
.cbar.lead { padding-inline-start: 5px; }
.cbar.lead .input-wrap { margin-inline-start: 2px; }
.cbar.rec { border-radius: 999px; padding-inline-start: 5px; align-items: center; }
.cbar.rec .icon-btn, .cbar.rec .rec-stop { border-radius: 50%; }
.input-wrap { position: relative; flex: 1; min-width: 0; display: flex; }
textarea.input {
  flex: 1; width: 100%; resize: none; border: 0; background: transparent; font-size: 14px; line-height: 20px; padding: 5px 0;
  max-height: 120px; min-height: 30px; color: var(--fg); transition: height .12s var(--ease); scrollbar-width: thin;
}
textarea.mirror { position: absolute; inset-inline: 0; top: 0; height: 0 !important; min-height: 0; visibility: hidden; pointer-events: none; overflow: hidden; transition: none; }
textarea.input:disabled { cursor: not-allowed; }
textarea.input::placeholder, input.field::placeholder { color: var(--fg-4); }
.send {
  width: 30px; height: 30px; flex: none; border-radius: var(--r-ctl, 8px); display: grid; place-items: center;
  background: var(--accent); color: var(--accent-fg); opacity: .28; transform: scale(.9);
  transition: opacity .16s, transform .18s var(--ease);
}
.send.ready { opacity: 1; transform: none; }
.send.ready:hover { transform: translateY(-1px); }
.send.ready:active { transform: scale(.9); transition-duration: .06s; }
.send:disabled { cursor: default; }
.drop { position: absolute; inset: 0; z-index: 3; display: grid; place-items: center; background: color-mix(in srgb, var(--bg) 88%, transparent); border: 1.5px dashed var(--line-2); border-radius: inherit; font-size: 13px; font-weight: 500; color: var(--fg-2); animation: fade .12s ease-out; }
@keyframes fade { from { opacity: 0; } to { opacity: 1; } }
.capture { margin: 12px 14px 4px; padding: 14px; border: 1px solid var(--line); border-radius: var(--r-card, 10px); display: flex; flex-direction: column; gap: 8px; background: var(--bg-3); animation: rise .2s var(--ease) both; }
.capture p { font-size: 13px; color: var(--fg-2); }
input.field { height: 36px; border: 1px solid var(--line); border-radius: var(--r-ctl, 8px); padding: 0 12px; background: var(--bg); font-size: 13.5px; color: var(--fg); transition: border-color .15s, box-shadow .15s; }
input.field:hover { border-color: var(--line-2); }
input.field:focus { border-color: var(--fg-4); box-shadow: 0 0 0 3px var(--ring); }
.err { color: var(--danger); font-size: 12px; margin-top: 6px; }
.verify { margin: 12px 14px 4px; display: flex; align-items: flex-start; gap: 10px; padding: 11px 6px 11px 12px; border-radius: var(--r-card, 10px); background: var(--bg-3); border: 1px solid var(--line); animation: rise .2s var(--ease) both; }
.verify-ic { width: 26px; height: 26px; flex: none; display: grid; place-items: center; border-radius: 999px; background: var(--bg); color: var(--fg-2); box-shadow: 0 0 0 1px var(--line); }
.verify.ok { align-items: center; background: var(--ok-soft); border-color: transparent; }
.verify.ok.merged { align-items: flex-start; }
.home-body > .verify { margin: 0 0 12px; }
.verify.ok .verify-ic { color: var(--ok); box-shadow: none; }
.verify-text { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; font-size: 12.5px; line-height: 18px; color: var(--fg-2); overflow-wrap: anywhere; }
.verify-text b { font-size: 13px; font-weight: 600; color: var(--fg); }
.verify-row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-top: 8px; }
.verify-note { font-size: 12px; color: var(--fg-3); }
.verify-note.is-ok { color: var(--ok); }
.verify-x { width: 24px; height: 24px; margin-top: -3px; }
.foot { display: flex; align-items: center; justify-content: center; gap: 5px; height: 30px; font-size: 11px; color: var(--fg-4); border-top: 1px solid var(--line); text-decoration: none; flex: none; transition: color .12s; }
.foot:hover { color: var(--fg-2); }
[dir="rtl"] .flip svg { transform: scaleX(-1); }
[dir="rtl"] .link-row:hover .flip svg { transform: scaleX(-1) translate(1px, -1px); }
.time, .day, .meta { unicode-bidi: plaintext; }
.sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
.skel { height: 12px; border-radius: 4px; margin: 10px 14px; background: linear-gradient(90deg, var(--bg-2) 0%, var(--bg-3) 50%, var(--bg-2) 100%) 0 0 / 200% 100%; animation: skel 1.4s ease-in-out infinite; }
@keyframes skel { from { background-position: 100% 0; } to { background-position: -100% 0; } }

${Ae}

/* Touch screens: 16px fields, the size below which iOS Safari zooms in on focus. */
@media (pointer: coarse) { textarea.input, input.field { font-size: max(16px, 1em); } }
@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after { animation: none !important; transition: none !important; scroll-behavior: auto !important; }
  .t-running span:last-child { -webkit-text-fill-color: currentColor; background: none; }
  .dots span { opacity: .55; }
}
`;
function lr(e) {
	return e.status === "solved" || e.status === "closed";
}
function ur(e) {
	let t = Date.parse(e.last_message_at);
	return Number.isFinite(t) ? t : 0;
}
function dr(e) {
	return [...e].sort((e, t) => Number(lr(e)) - Number(lr(t)) || ur(t) - ur(e));
}
function fr(e, t = Date.now()) {
	let n = dr(e), r = t - 2592e6, i = n.filter((e) => !lr(e) || ur(e) >= r).slice(0, 6);
	return {
		shown: i,
		hidden: n.length - i.length
	};
}
// node_modules/.pnpm/preact@11.2.0/node_modules/preact/jsx-runtime/dist/jsxRuntime.mjs
var pr = Symbol.for("pv"), mr = 0;
Array.isArray;
function Q(t, n, r, i, a, o) {
	n || (n = {});
	var s, c, l = n;
	if ("ref" in l && typeof t != "function") for (c in l = {}, n) c == "ref" ? s = n[c] : l[c] = n[c];
	var u = {
		type: t,
		props: l,
		key: r,
		ref: s,
		__k: null,
		__: null,
		__b: 0,
		__e: null,
		__c: null,
		constructor: pr,
		__v: --mr,
		__i: -1,
		__u: 0
	};
	return (a || o) && (u.__source = a, u.__self = o), e.vnode && e.vnode(u), u;
}
// widget/src/icons.tsx
var $ = (e, t = 16, n = 1.75) => /* @__PURE__ */ Q("svg", {
	width: t,
	height: t,
	viewBox: "0 0 24 24",
	fill: "none",
	stroke: "currentColor",
	"stroke-width": n,
	"stroke-linecap": "round",
	"stroke-linejoin": "round",
	"aria-hidden": "true",
	children: e
}), hr = (e = 16) => $(/* @__PURE__ */ Q("path", { d: "M18 6 6 18M6 6l12 12" }), e), gr = () => $(/* @__PURE__ */ Q("path", { d: "m15 18-6-6 6-6" })), _r = () => $(/* @__PURE__ */ Q("path", { d: "m21.4 11.1-9.2 9.2a6 6 0 0 1-8.5-8.5l9.2-9.2a4 4 0 0 1 5.7 5.7l-9.2 9.2a2 2 0 0 1-2.8-2.8l8.5-8.5" })), vr = () => $(/* @__PURE__ */ Q("path", { d: "M12 19V5M5 12l7-7 7 7" }), 16, 2), yr = () => $(/* @__PURE__ */ Q("path", { d: "M12 5v14M19 12l-7 7-7-7" }), 14, 2), br = () => $(/* @__PURE__ */ Q("path", { d: "M7 17 17 7M8 7h9v9" }), 14), xr = () => $(/* @__PURE__ */ Q("path", { d: "M5 12h14M13 6l6 6-6 6" }), 15), Sr = () => $(/* @__PURE__ */ Q(b, { children: [/* @__PURE__ */ Q("rect", {
	x: "9",
	y: "3",
	width: "6",
	height: "11",
	rx: "3"
}), /* @__PURE__ */ Q("path", { d: "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21" })] })), Cr = () => /* @__PURE__ */ Q("svg", {
	width: "12",
	height: "12",
	viewBox: "0 0 24 24",
	"aria-hidden": "true",
	children: /* @__PURE__ */ Q("rect", {
		x: "4",
		y: "4",
		width: "16",
		height: "16",
		rx: "3",
		fill: "currentColor"
	})
}), wr = (e = 14) => /* @__PURE__ */ Q("svg", {
	width: e,
	height: e,
	viewBox: "0 0 24 24",
	"aria-hidden": "true",
	children: /* @__PURE__ */ Q("path", {
		d: "M7 4.5v15a1 1 0 0 0 1.5.86l12.5-7.5a1 1 0 0 0 0-1.72L8.5 3.64A1 1 0 0 0 7 4.5Z",
		fill: "currentColor"
	})
}), Tr = (e = 14) => /* @__PURE__ */ Q("svg", {
	width: e,
	height: e,
	viewBox: "0 0 24 24",
	"aria-hidden": "true",
	children: [/* @__PURE__ */ Q("rect", {
		x: "5.5",
		y: "4",
		width: "4.5",
		height: "16",
		rx: "1.2",
		fill: "currentColor"
	}), /* @__PURE__ */ Q("rect", {
		x: "14",
		y: "4",
		width: "4.5",
		height: "16",
		rx: "1.2",
		fill: "currentColor"
	})]
}), Er = () => $(/* @__PURE__ */ Q("path", { d: "M4 7h16M10 11v6M14 11v6M5.5 7l1 12a2 2 0 0 0 2 2h7a2 2 0 0 0 2-2l1-12M9 7V4.5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1V7" }), 15), Dr = () => $(/* @__PURE__ */ Q("path", { d: "M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8zM14 3v5h5" }), 14), Or = () => $(/* @__PURE__ */ Q("path", { d: "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1" }), 12, 2), kr = (e = 14) => $(/* @__PURE__ */ Q(b, { children: [/* @__PURE__ */ Q("circle", {
	cx: "12",
	cy: "8",
	r: "3.5"
}), /* @__PURE__ */ Q("path", { d: "M5 20a7 7 0 0 1 14 0" })] }), e), Ar = (e = 14) => $(/* @__PURE__ */ Q("path", { d: "M20 6 9 17l-5-5" }), e, 2.25), jr = (e = 12) => $(/* @__PURE__ */ Q("path", { d: "M17 7 7 17M7 7l10 10" }), e, 2.25), Mr = (e = 14) => $(/* @__PURE__ */ Q(b, { children: [/* @__PURE__ */ Q("rect", {
	x: "3",
	y: "5",
	width: "18",
	height: "14",
	rx: "2.5"
}), /* @__PURE__ */ Q("path", { d: "m4 7 8 6 8-6" })] }), e, 2), Nr = (e = 12) => $(/* @__PURE__ */ Q(b, { children: [/* @__PURE__ */ Q("circle", {
	cx: "12",
	cy: "12",
	r: "8.5"
}), /* @__PURE__ */ Q("path", { d: "M12 7.5V12l3 2" })] }), e, 2), Pr = (e = 12) => $(/* @__PURE__ */ Q("path", { d: "M13 3 5 13.5h6L10 21l8-10.5h-6L13 3Z" }), e, 2), Fr = () => $(/* @__PURE__ */ Q("path", { d: "M7 10v10M7 10l4-7a2 2 0 0 1 3 2l-1 4h5.5a2 2 0 0 1 2 2.4l-1.3 6.4a2 2 0 0 1-2 1.6H7m0-9.4H4.5a1 1 0 0 0-1 1V19a1 1 0 0 0 1 1H7" }), 14), Ir = () => $(/* @__PURE__ */ Q("path", { d: "M17 14V4m0 10-4 7a2 2 0 0 1-3-2l1-4H5.5a2 2 0 0 1-2-2.4l1.3-6.4a2 2 0 0 1 2-1.6H17m0 9.4h2.5a1 1 0 0 0 1-1V5a1 1 0 0 0-1-1H17" }), 14), Lr = (e = 24) => /* @__PURE__ */ Q("svg", {
	width: e,
	height: e,
	viewBox: "0 0 24 24",
	fill: "none",
	"aria-hidden": "true",
	children: /* @__PURE__ */ Q("path", {
		fill: "currentColor",
		d: "M12 3.5c-4.9 0-8.75 3.43-8.75 7.75 0 2.3 1.1 4.36 2.86 5.78-.13 1.12-.6 2.2-1.37 3.08a.5.5 0 0 0 .44.83c1.9-.2 3.47-.86 4.62-1.67.7.15 1.45.23 2.2.23 4.9 0 8.75-3.43 8.75-7.75S16.9 3.5 12 3.5Z"
	})
}), Rr = () => /* @__PURE__ */ Q("svg", {
	class: "spin",
	width: "12",
	height: "12",
	viewBox: "0 0 24 24",
	fill: "none",
	"aria-hidden": "true",
	children: [/* @__PURE__ */ Q("circle", {
		cx: "12",
		cy: "12",
		r: "9",
		stroke: "currentColor",
		"stroke-opacity": ".22",
		"stroke-width": "3"
	}), /* @__PURE__ */ Q("path", {
		d: "M21 12a9 9 0 0 0-9-9",
		stroke: "currentColor",
		"stroke-width": "3",
		"stroke-linecap": "round"
	})]
}), zr = ({ s: e = 10 }) => /* @__PURE__ */ Q("svg", {
	width: e,
	height: e,
	viewBox: "0 0 64 64",
	"aria-hidden": "true",
	children: /* @__PURE__ */ Q("path", {
		fill: "currentColor",
		d: "M11 4h12a7 7 0 0 1 7 7v12a7 7 0 0 1-7 7h-12a7 7 0 0 1-7-7v-12a7 7 0 0 1 7-7Z M47 4a13 13 0 1 1 0 26a13 13 0 1 1 0-26Z M11 34h12a7 7 0 0 1 7 7v12a7 7 0 0 1-7 7h-12a7 7 0 0 1-7-7v-12a7 7 0 0 1 7-7Z M41 34h12a7 7 0 0 1 7 7v12a7 7 0 0 1-7 7h-12a7 7 0 0 1-7-7v-12a7 7 0 0 1 7-7Z"
	})
}), Br = /* @__PURE__ */ new Map();
function Vr(e) {
	let t = Ne(e), n = JSON.stringify(t), r = Br.get(n);
	return r === void 0 && (r = ke(t), Br.size >= 32 && Br.clear(), Br.set(n, r)), r;
}
var Hr = ({ look: e, anim: t }) => /* @__PURE__ */ Q("span", {
	class: `face${t ? " odb-anim" : ""}`,
	"aria-hidden": "true",
	dangerouslySetInnerHTML: { __html: Vr(e) }
}), Ur = [
	["audio/webm;codecs=opus", ".webm"],
	["audio/webm", ".webm"],
	["audio/mp4", ".m4a"],
	["audio/ogg;codecs=opus", ".ogg"],
	["audio/ogg", ".ogg"]
];
function Wr() {
	var e;
	return typeof MediaRecorder < "u" && !!((e = navigator.mediaDevices) != null && e.getUserMedia);
}
function Gr(e) {
	var t;
	return (t = Ur.find(([t]) => e(t))) == null ? void 0 : t[0];
}
function Kr(e) {
	var t, n;
	let r = e.split(";")[0].trim().toLowerCase();
	return (t = (n = Ur.find(([e]) => e.split(";")[0] === r)) == null ? void 0 : n[1]) == null ? null : t;
}
function qr(e) {
	let t = Math.max(0, Math.floor(Number.isFinite(e) ? e : 0));
	return `${Math.floor(t / 60)}:${String(t % 60).padStart(2, "0")}`;
}
function Jr(e) {
	if (!e.length) return 0;
	let t = 0;
	for (let n of e) t += ((n - 128) / 128) ** 2;
	return Math.min(1, Math.sqrt(Math.sqrt(t / e.length)) * 1.6);
}
function Yr() {
	var e;
	let t = (e = window.AudioContext) == null ? window.webkitAudioContext : e;
	try {
		return t ? new t() : null;
	} catch {
		return null;
	}
}
function Xr(e, t) {
	try {
		let n = e.createAnalyser();
		n.fftSize = 512;
		let r = e.createGain();
		r.gain.value = 0, e.createMediaStreamSource(t).connect(n), n.connect(r).connect(e.destination), e.resume().catch(() => {});
		let i = new Uint8Array(n.fftSize);
		return {
			read: () => (n.getByteTimeDomainData(i), Jr(i)),
			running: () => e.state === "running",
			close: () => void e.close().catch(() => {})
		};
	} catch {
		return e.close().catch(() => {}), null;
	}
}
var Zr = () => Array(32).fill(0);
function Qr(e, t) {
	let [n, r] = J("idle"), [i, a] = J(0), [o, s] = J(""), [c, l] = J(null), u = X(null), d = X(null), f = X(!0), p = X(t);
	return p.current = t, Y(() => (f.current = !0, () => {
		var e;
		f.current = !1, (e = d.current) == null || e.close();
		let t = u.current;
		u.current = null, (t == null ? void 0 : t.state) === "recording" && t.stop();
	}), []), {
		phase: n,
		elapsed: i,
		error: o,
		levels: c,
		start: async () => {
			if (n !== "idle") return;
			s(""), r("asking");
			let t = Yr(), i;
			try {
				i = await navigator.mediaDevices.getUserMedia({ audio: !0 });
			} catch (e) {
				t == null || t.close().catch(() => {}), r("idle"), s(W((e == null ? void 0 : e.name) === "NotAllowedError" ? "micBlocked" : "micFailed"));
				return;
			}
			let o = t ? Xr(t, i) : null, c = () => {
				i.getTracks().forEach((e) => e.stop()), o == null || o.close();
			};
			if (!f.current) return c();
			let m = Gr((e) => MediaRecorder.isTypeSupported(e)), h;
			try {
				h = new MediaRecorder(i, {
					...m ? { mimeType: m } : {},
					audioBitsPerSecond: 64e3
				});
			} catch {
				c(), r("idle"), s(W("micFailed"));
				return;
			}
			let g = [], _ = Date.now(), v = 0;
			h.ondataavailable = (e) => {
				e.data.size && g.push(e.data);
			}, h.onstop = () => {
				clearInterval(v), c();
				let t = u.current === h;
				if (u.current = null, d.current === o && (d.current = null), !t) return;
				r("idle"), a(0), l(null);
				let n = h.mimeType || m || "", i = Kr(n), f = new Blob(g, { type: n.split(";")[0] });
				if (!i || !f.size) return s(W("micFailed"));
				let y = Math.min(e, (Date.now() - _) / 1e3), b = new File([f], W("voiceFileName") + i, { type: f.type });
				p.current({
					file: b,
					url: URL.createObjectURL(f),
					seconds: y
				});
			}, u.current = h, d.current = o, h.start(250), r("recording"), l(o ? Zr() : null), v = window.setInterval(() => {
				let t = (Date.now() - _) / 1e3;
				a(Math.min(t, e)), o != null && o.running() ? l((e) => [...(e == null ? Zr() : e).slice(1), o.read()]) : o && t > 1 && l(null), t >= e && h.state === "recording" && h.stop();
			}, 100);
		},
		stop: () => {
			var e;
			((e = u.current) == null ? void 0 : e.state) === "recording" && u.current.stop();
		},
		cancel: () => {
			let e = u.current;
			u.current = null, (e == null ? void 0 : e.state) === "recording" && e.stop(), r("idle"), a(0), l(null);
		}
	};
}
function $r({ src: e, seconds: t, action: n }) {
	let r = X(null), i = X(!1), [a, o] = J(!1), [s, c] = J(0), [l, u] = J(t == null ? 0 : t), d = () => {
		let e = r.current;
		if (e && !t) {
			if (Number.isFinite(e.duration)) return u(e.duration);
			i.current = !0, e.currentTime = 1e7;
		}
	}, f = () => {
		let e = r.current;
		e && (i.current ? (i.current = !1, Number.isFinite(e.duration) && u(e.duration), e.currentTime = 0) : c(e.currentTime));
	}, p = () => {
		let e = r.current;
		e && (e.paused ? e.play().catch(() => o(!1)) : e.pause());
	}, m = (e) => {
		let t = r.current;
		t && l && (t.currentTime = Math.min(l, Math.max(0, e)), c(t.currentTime));
	}, h = (e) => {
		let t = e.currentTarget.getBoundingClientRect();
		if (!t.width) return;
		let n = Math.min(1, Math.max(0, (e.clientX - t.left) / t.width)), r = getComputedStyle(e.currentTarget).direction === "rtl";
		m((r ? 1 - n : n) * l);
	}, g = (e) => {
		let t = getComputedStyle(e.currentTarget).direction === "rtl", n = {
			ArrowRight: t ? -5 : 5,
			ArrowLeft: t ? 5 : -5,
			ArrowUp: 5,
			ArrowDown: -5
		}[e.key];
		if (n !== void 0) m(s + n);
		else if (e.key === "Home") m(0);
		else if (e.key === "End") m(l);
		else return;
		e.preventDefault();
	}, _ = l ? Math.min(100, s / l * 100) : 0;
	return /* @__PURE__ */ Q("div", {
		class: `voice${a ? " playing" : ""}`,
		children: [
			/* @__PURE__ */ Q("button", {
				type: "button",
				class: "voice-play",
				"aria-label": W(a ? "pauseVoice" : "playVoice"),
				onClick: p,
				children: a ? Tr() : wr()
			}),
			/* @__PURE__ */ Q("div", {
				class: "voice-track",
				role: "slider",
				tabIndex: 0,
				"aria-label": W("voiceFileName"),
				"aria-valuemin": 0,
				"aria-valuemax": Math.round(l),
				"aria-valuenow": Math.round(s),
				"aria-valuetext": `${qr(s)} / ${qr(l)}`,
				onClick: h,
				onKeyDown: g,
				children: /* @__PURE__ */ Q("span", { style: { width: `${_}%` } })
			}),
			/* @__PURE__ */ Q("span", {
				class: "voice-time",
				children: qr(a || s > 0 ? s : l)
			}),
			n,
			/* @__PURE__ */ Q("audio", {
				ref: r,
				src: e,
				preload: "metadata",
				onLoadedMetadata: d,
				onTimeUpdate: f,
				onPlay: () => o(!0),
				onPause: () => o(!1),
				onEnded: () => {
					o(!1), c(0);
				}
			})
		]
	});
}
// widget/src/messages.tsx
var ei = () => typeof matchMedia == "function" && matchMedia("(prefers-reduced-motion: reduce)").matches, ti = () => /* @__PURE__ */ Q("span", {
	class: "dots",
	"aria-hidden": "true",
	children: [
		/* @__PURE__ */ Q("span", {}),
		/* @__PURE__ */ Q("span", {}),
		/* @__PURE__ */ Q("span", {})
	]
});
function ni({ bot: e, size: t = 18, anim: n }) {
	let [r, i] = J(null), a = e.look.kind === "image" && e.avatar_url && r !== e.avatar_url ? e.avatar_url : null;
	return /* @__PURE__ */ Q("span", {
		class: `av bot-av${a ? " is-pic" : ""}`,
		style: {
			width: `${t}px`,
			height: `${t}px`
		},
		"aria-hidden": "true",
		children: a ? /* @__PURE__ */ Q("img", {
			src: a,
			alt: "",
			referrerpolicy: "no-referrer",
			onError: () => i(a)
		}) : /* @__PURE__ */ Q(Hr, {
			look: e.look,
			anim: n
		})
	});
}
function ri({ p: e, size: t = 18, one: n }) {
	return /* @__PURE__ */ Q("span", {
		class: "av",
		style: {
			width: `${t}px`,
			height: `${t}px`,
			fontSize: `${Math.round(t * .42)}px`
		},
		"aria-hidden": "true",
		children: e.avatar_url ? /* @__PURE__ */ Q("img", {
			src: e.avatar_url,
			alt: "",
			referrerpolicy: "no-referrer"
		}) : n ? e.name.trim().charAt(0).toUpperCase() || "?" : Ve(e.name)
	});
}
function ii({ team: e, bot: t, size: n = 24 }) {
	return !e.length && !t ? null : /* @__PURE__ */ Q("span", {
		class: "stack",
		"aria-hidden": "true",
		children: [t && /* @__PURE__ */ Q(ni, {
			bot: t,
			size: n,
			anim: !0
		}), e.slice(0, 3).map((e, t) => /* @__PURE__ */ Q(ri, {
			p: e,
			size: n,
			one: !0
		}, `${e.name}-${t}`))]
	});
}
function ai({ bot: e, role: t }) {
	return /* @__PURE__ */ Q("div", {
		class: "who",
		children: [
			/* @__PURE__ */ Q(ni, { bot: e }),
			/* @__PURE__ */ Q("span", {
				class: "who-name",
				children: e.name
			}),
			t && /* @__PURE__ */ Q("span", {
				class: "who-role",
				dir: "auto",
				children: t
			}),
			/* @__PURE__ */ Q("span", {
				class: "ai-pill",
				title: W("aiAnswer"),
				children: [/* @__PURE__ */ Q("span", {
					class: "sr",
					children: W("aiAnswer")
				}), /* @__PURE__ */ Q("span", {
					"aria-hidden": "true",
					children: W("ai")
				})]
			})
		]
	});
}
function oi({ m: e, me: t, grouped: n, onRetry: r }) {
	var i, a, o;
	let s = (i = (a = e.author.user) == null ? void 0 : a.name) == null ? e.author.type === "system" ? W("automated") : W("support") : i, c = t ? !!e.body_text : !!(e.body_html || e.body_text), l = t ? null : ct(e);
	return /* @__PURE__ */ Q("div", {
		class: `row ${t ? "me" : "them"}${n ? "" : " gap"}${e.local === "pending" ? " is-pending" : ""}`,
		children: [
			!t && !n && l && /* @__PURE__ */ Q(ai, { bot: l }),
			!t && !n && !l && /* @__PURE__ */ Q("div", {
				class: "who",
				children: [/* @__PURE__ */ Q(ri, { p: {
					name: s,
					avatar_url: ((o = e.author.user) == null ? void 0 : o.avatar_url) || null
				} }), /* @__PURE__ */ Q("span", {
					class: "who-name",
					children: s
				})]
			}),
			c && (t || !e.body_html ? /* @__PURE__ */ Q("div", {
				class: "msg",
				dir: "auto",
				children: e.body_text
			}) : /* @__PURE__ */ Q("div", {
				class: "msg",
				dangerouslySetInnerHTML: { __html: Ut(Le(e.body_html)) }
			})),
			e.attachments.length > 0 && /* @__PURE__ */ Q("div", {
				class: "files",
				children: e.attachments.map((e) => /* @__PURE__ */ Q(si, { a: e }, e.id))
			}),
			e.local === "failed" ? /* @__PURE__ */ Q("div", {
				class: "meta failed",
				children: [
					W("notSent"),
					" ",
					/* @__PURE__ */ Q("button", {
						onClick: r,
						children: W("retry")
					})
				]
			}) : e.local === "pending" ? /* @__PURE__ */ Q("div", {
				class: "meta",
				children: W("sending")
			}) : !n || t ? /* @__PURE__ */ Q("div", {
				class: "meta",
				children: Ct(e.created_at)
			}) : null
		]
	});
}
function si({ a: e }) {
	return e.content_type.startsWith("audio/") && e.url ? /* @__PURE__ */ Q($r, { src: e.url }) : e.content_type.startsWith("image/") && e.url ? /* @__PURE__ */ Q("a", {
		href: e.url,
		target: "_blank",
		rel: "noopener noreferrer",
		children: /* @__PURE__ */ Q("img", {
			class: "thumb",
			src: e.url,
			alt: e.filename,
			loading: "lazy"
		})
	}) : /* @__PURE__ */ Q("a", {
		class: "chip",
		href: e.url || void 0,
		target: "_blank",
		rel: "noopener noreferrer",
		children: [
			/* @__PURE__ */ Q(Dr, {}),
			/* @__PURE__ */ Q("span", { children: e.filename }),
			/* @__PURE__ */ Q("small", { children: Be(e.size_bytes) })
		]
	});
}
function ci({ c: e, m: t, convId: n, bot: r, offer: i, swapped: a, rating: o, action: s, landed: c }) {
	let l = kn(() => {
		if (!t.body_html) return null;
		let e = He(Le(t.body_html));
		return {
			...e,
			html: Ut(e.html)
		};
	}, [t.body_html]), u = kn(() => qe(t.author.bot), [t.author.bot]);
	return /* @__PURE__ */ Q("div", {
		class: `row them gap ai${a ? " no-enter" : ""}`,
		"data-bot-state": c ? "happy" : void 0,
		children: [
			/* @__PURE__ */ Q(ai, { bot: Ye(u, r) }),
			l ? /* @__PURE__ */ Q("div", {
				class: "msg",
				dangerouslySetInnerHTML: { __html: l.html }
			}) : /* @__PURE__ */ Q("div", {
				class: "msg",
				dir: "auto",
				children: t.body_text
			}),
			l && l.sources.length > 0 && /* @__PURE__ */ Q("div", {
				class: "sources",
				"aria-label": W("sources"),
				children: l.sources.map((e, t) => /* @__PURE__ */ Q("a", {
					class: "src",
					href: e.href,
					target: "_blank",
					rel: "noopener noreferrer",
					style: { "--i": t },
					title: Ue(e.href),
					children: [/* @__PURE__ */ Q(Or, {}), /* @__PURE__ */ Q("span", { children: e.title })]
				}, e.href))
			}),
			t.ai_action && n && /* @__PURE__ */ Q(ui, {
				a: t.ai_action,
				ui: s,
				onDecide: (r) => void e.decide(n, t.ai_action, r)
			}),
			i && /* @__PURE__ */ Q("div", {
				class: "offer",
				children: [/* @__PURE__ */ Q("button", {
					class: "handoff",
					disabled: i === "pending",
					"aria-busy": i === "pending",
					onClick: () => n && void e.handoff(n),
					children: [i === "pending" ? /* @__PURE__ */ Q(Rr, {}) : kr(), W("talkToPerson")]
				}), i === "failed" && /* @__PURE__ */ Q("div", {
					class: "meta failed",
					children: W("handoffFailed")
				})]
			}),
			/* @__PURE__ */ Q("div", {
				class: "meta-row",
				children: [/* @__PURE__ */ Q("span", {
					class: "meta",
					children: Ct(t.created_at)
				}), n && !t.local && /* @__PURE__ */ Q("span", {
					class: `rate${o ? " rated" : ""}`,
					children: [/* @__PURE__ */ Q("button", {
						class: `rate-btn${o === "up" ? " on" : ""}`,
						"aria-pressed": o === "up",
						"aria-label": W("rateUp"),
						title: W("rateUp"),
						onClick: () => void e.rate(n, t, "up"),
						children: /* @__PURE__ */ Q(Fr, {})
					}), /* @__PURE__ */ Q("button", {
						class: `rate-btn${o === "down" ? " on" : ""}`,
						"aria-pressed": o === "down",
						"aria-label": W("rateDown"),
						title: W("rateDown"),
						onClick: () => void e.rate(n, t, "down"),
						children: /* @__PURE__ */ Q(Ir, {})
					})]
				})]
			})
		]
	});
}
var li = {
	confirmed: {
		label: () => W("actionConfirmed"),
		icon: () => Ar(11)
	},
	declined: {
		label: () => W("actionDeclined"),
		icon: () => jr(10)
	},
	expired: {
		label: () => W("actionExpired"),
		icon: () => Nr(11)
	},
	failed: {
		label: () => W("actionFailed"),
		icon: () => jr(10)
	}
};
function ui({ a: e, ui: t, onDecide: n }) {
	let r = pt(e, t), i = r === "pending" ? t == null ? void 0 : t.busy : void 0;
	return /* @__PURE__ */ Q("div", {
		class: `action s-${r}`,
		role: "group",
		"aria-label": e.title,
		children: [
			/* @__PURE__ */ Q("div", {
				class: "action-top",
				children: [/* @__PURE__ */ Q("span", {
					class: "action-tool",
					children: [Pr(11), e.tool]
				}), r === "pending" ? /* @__PURE__ */ Q("span", {
					class: "action-need",
					children: W("actionPending")
				}) : /* @__PURE__ */ Q("span", {
					class: `pill p-${r}`,
					role: "status",
					children: [li[r].icon(), li[r].label()]
				})]
			}),
			/* @__PURE__ */ Q("div", {
				class: "action-title",
				children: e.title
			}),
			e.summary && /* @__PURE__ */ Q("div", {
				class: "action-sum",
				children: e.summary
			}),
			/* @__PURE__ */ Q("div", {
				class: "action-btns",
				"data-open": r === "pending" ? "" : void 0,
				children: /* @__PURE__ */ Q("div", { children: [/* @__PURE__ */ Q("button", {
					class: "btn ghost",
					disabled: !!i || r !== "pending",
					"aria-busy": i === "decline",
					onClick: () => n("decline"),
					children: [i === "decline" && /* @__PURE__ */ Q(Rr, {}), W("cancel")]
				}), /* @__PURE__ */ Q("button", {
					class: "btn solid",
					disabled: !!i || r !== "pending",
					"aria-busy": i === "confirm",
					onClick: () => n("confirm"),
					children: [i === "confirm" && /* @__PURE__ */ Q(Rr, {}), W("confirm")]
				})] })
			}),
			(t == null ? void 0 : t.error) && r === "pending" && /* @__PURE__ */ Q("div", {
				class: "err",
				children: W("actionError")
			})
		]
	});
}
function di(e, t) {
	let [n, r] = J(() => t ? 0 : e.length), i = X(e.length);
	return i.current = e.length, Y(() => {
		if (ei()) {
			r(e.length);
			return;
		}
		if (n >= e.length) return;
		let t = requestAnimationFrame(() => r((e) => Math.min(i.current, e + Math.max(2, Math.ceil((i.current - e) * .18)))));
		return () => cancelAnimationFrame(t);
	}, [n, e]), e.slice(0, Math.min(n, e.length));
}
function fi({ text: e, writing: t }) {
	let n = di(e, !0), r = kn(() => rn(n, !0), [n]);
	return /* @__PURE__ */ Q("div", {
		class: `md${t || n.length < e.length ? " writing" : ""}`,
		children: r
	});
}
function pi({ name: e, status: t }) {
	return /* @__PURE__ */ Q("div", {
		class: `tool t-${t}`,
		children: [/* @__PURE__ */ Q("span", {
			class: "tool-ic",
			children: t === "running" ? /* @__PURE__ */ Q(Rr, {}) : t === "done" ? Ar(11) : jr(10)
		}), /* @__PURE__ */ Q("span", { children: W(t === "running" ? "checking" : t === "done" ? "checked" : "toolFailed", { tool: e }) })]
	});
}
function mi({ r: e, bot: t }) {
	let n = !e.partial && e.text.trim() !== "", r = Ye(e.bot, t), i = r.name, a = e.phase === "typing" || e.phase === "streaming";
	return /* @__PURE__ */ Q("div", {
		class: `row them gap ai live${e.phase === "leaving" ? " leaving" : ""}`,
		"aria-busy": "true",
		"data-bot-state": a ? "thinking" : void 0,
		children: [/* @__PURE__ */ Q(ai, { bot: r }), /* @__PURE__ */ Q("div", {
			class: "msg",
			children: [e.tools.length > 0 && /* @__PURE__ */ Q("div", {
				class: "tools",
				children: e.tools.map((e, t) => /* @__PURE__ */ Q(pi, {
					name: e.name,
					status: e.status
				}, t))
			}), n ? /* @__PURE__ */ Q(fi, {
				text: e.text,
				writing: e.phase === "streaming"
			}) : !e.tools.some((e) => e.status === "running") && /* @__PURE__ */ Q("span", {
				class: "typing-dots",
				role: "status",
				"aria-label": W("botTyping", { name: i }),
				children: /* @__PURE__ */ Q(ti, {})
			})]
		})]
	});
}
function hi({ bot: e, text: t }) {
	return /* @__PURE__ */ Q("div", {
		class: "row them gap ai greeting",
		children: [/* @__PURE__ */ Q(ai, {
			bot: e,
			role: e.role
		}), /* @__PURE__ */ Q("div", {
			class: "msg",
			dir: "auto",
			children: t
		})]
	});
}
function gi() {
	return /* @__PURE__ */ Q("div", {
		class: "handed",
		role: "status",
		children: [/* @__PURE__ */ Q("span", {
			class: "handed-ic",
			children: kr(15)
		}), /* @__PURE__ */ Q("span", {
			class: "handed-text",
			children: [/* @__PURE__ */ Q("b", { children: W("handedOff") }), /* @__PURE__ */ Q("span", { children: W("handedOffHint") })]
		})]
	});
}
// widget/src/ui.tsx
var _i = 15e3, vi = 700, yi = (e) => ({
	id: "typing",
	ticket_id: e,
	bot: null,
	text: "",
	tools: [],
	phase: "typing",
	partial: !1,
	message_id: null,
	handoff: !1,
	action_id: null,
	at: 0
}), bi = Je(null), xi = (e) => {
	var t;
	return (t = e == null ? void 0 : e.bot) == null ? bi : t;
}, Si = (e) => {
	var t;
	return (e == null ? void 0 : e.title) || (e == null || (t = e.brand) == null ? void 0 : t.name) || (e == null ? void 0 : e.workspace_name) || W("support");
}, Ci = (e) => (e == null ? void 0 : e.subtitle) || (e != null && e.ai_answers ? W("replyTimeAi", { name: xi(e).name }) : W("replyTime"));
function wi(e) {
	var t, n;
	let r = (t = (n = e.config) == null ? void 0 : n.theme) == null ? "auto" : t;
	return r === "auto" ? e.dark === null ? "auto" : e.dark ? "dark" : "light" : r;
}
function Ti({ c: e }) {
	var t;
	let n = Bn(e.store), r = X(null), i = X(null), [a, o] = J(""), [s, c] = J([]), [l, u] = J(""), [d, f] = J(!1), [p, m] = J(n.open), [h, g] = J(!1), _ = n.config;
	Y(() => {
		e.announce = (e) => {
			o(""), requestAnimationFrame(() => o(e));
		};
	}, [e]), Y(() => {
		if (n.open) {
			m(!0), g(!1);
			return;
		}
		if (!p) return;
		if (ei()) {
			m(!1);
			return;
		}
		g(!0);
		let e = setTimeout(() => {
			m(!1), g(!1);
		}, 160);
		return () => clearTimeout(e);
	}, [n.open]);
	let v = X(n.open);
	Y(() => {
		if (!n.preview) {
			var e;
			n.open && !v.current ? requestAnimationFrame(() => {
				var e, t;
				let n = r.current, i = (e = (t = n == null ? void 0 : n.querySelector("textarea:not(:disabled)")) == null ? n == null ? void 0 : n.querySelector(".primary:not(:disabled), .topic:not(:disabled)") : t) == null ? n == null ? void 0 : n.querySelector("button") : e;
				i == null || i.focus({ preventScroll: !0 });
			}) : !n.open && v.current && ((e = i.current) == null || e.focus());
		}
		v.current = n.open;
	}, [n.open, n.preview]);
	let y = (t) => {
		if (t.key === "Escape") {
			t.stopPropagation(), e.close();
			return;
		}
		if (t.key !== "Tab" || !r.current) return;
		let n = Array.from(r.current.querySelectorAll("button:not(:disabled), textarea:not(:disabled), input:not([hidden]), a[href]")).filter((e) => e.offsetParent !== null);
		if (!n.length) return;
		let i = r.current.getRootNode(), a = n[0], o = n[n.length - 1];
		t.shiftKey && i.activeElement === a ? (t.preventDefault(), o.focus()) : !t.shiftKey && i.activeElement === o && (t.preventDefault(), a.focus());
	}, b = (t) => {
		if (!t || !Ze(_)) return;
		let r = Array.from(t);
		if (!r.length) return;
		let i = _ == null ? void 0 : _.attachment_extensions, a = r.find((e) => Qe(e, i));
		u(a ? W(Qe(a, i) === "size" ? "fileTooLarge" : "fileTypeRefused", { name: a.name }) : ""), n.view !== "thread" && e.newConversation();
		let o = r.filter((e) => !Qe(e, i)).slice(0, 5);
		o.length && c((e) => [...e, ...o].slice(0, 5));
	}, x = (_ == null ? void 0 : _.launcher) === "label";
	return /* @__PURE__ */ Q("div", {
		class: [
			"root",
			(_ == null ? void 0 : _.position) === "left" ? "pos-left" : "pos-right",
			`radius-${(t = _ == null ? void 0 : _.radius) == null ? "soft" : t}`,
			n.preview ? "preview" : "",
			_ ? "" : "pending"
		].filter(Boolean).join(" "),
		"data-theme": wi(n),
		dir: yt(n.lang) ? "rtl" : "ltr",
		lang: vt(),
		onPointerDown: () => (_ == null ? void 0 : _.sound) && cn(),
		children: [
			/* @__PURE__ */ Q("div", {
				class: "sr",
				"aria-live": "polite",
				children: a
			}),
			(n.open || p) && /* @__PURE__ */ Q("div", {
				ref: r,
				class: `panel${!n.open && h ? " leaving" : ""}`,
				role: "dialog",
				"aria-hidden": !n.open || void 0,
				"aria-label": W("chatWith", { name: Si(_) }),
				onKeyDown: y,
				onDragOver: (e) => {
					var t;
					Ze(_) && (t = e.dataTransfer) != null && t.types.includes("Files") && (e.preventDefault(), f(!0));
				},
				onDragLeave: (e) => {
					e.target === r.current && f(!1);
				},
				onDrop: (e) => {
					var t, n;
					e.preventDefault(), f(!1), b((t = (n = e.dataTransfer) == null ? void 0 : n.files) == null ? null : t);
				},
				children: [n.view === "home" ? /* @__PURE__ */ Q(Ai, { c: e }) : /* @__PURE__ */ Q(ji, {
					c: e,
					files: s,
					setFiles: c,
					addFiles: b,
					fileNote: l,
					setFileNote: u
				}), d && /* @__PURE__ */ Q("div", {
					class: "drop",
					children: W("dropFiles")
				})]
			}),
			_ && !n.open && n.teaser && /* @__PURE__ */ Q(Ei, {
				c: e,
				s: n
			}),
			_ && /* @__PURE__ */ Q("button", {
				ref: i,
				class: `launcher${x ? " pill" : ""}${n.open ? " hide-mobile" : ""}`,
				"aria-label": n.open ? W("closeChat") : n.unread ? W("openChatUnread", { count: n.unread }) : W("openChat"),
				"aria-expanded": n.open,
				onClick: () => e.toggle(),
				children: [
					/* @__PURE__ */ Q("span", {
						class: "l-ic",
						children: [/* @__PURE__ */ Q("span", {
							class: "ic ic-open",
							children: _.launcher_icon_url ? /* @__PURE__ */ Q("img", {
								src: _.launcher_icon_url,
								alt: "",
								referrerpolicy: "no-referrer"
							}) : Lr(x ? 20 : 24)
						}), /* @__PURE__ */ Q("span", {
							class: "ic ic-x",
							children: hr(x ? 18 : 22)
						})]
					}),
					x && /* @__PURE__ */ Q("span", {
						class: "l-label",
						"aria-hidden": "true",
						children: /* @__PURE__ */ Q("span", { children: _.launcher_label || W("chatWithUs") })
					}),
					!n.open && n.unread > 0 && /* @__PURE__ */ Q("span", {
						class: "badge",
						children: n.unread > 9 ? "9+" : n.unread
					}, n.unread)
				]
			})
		]
	});
}
function Ei({ c: e, s: t }) {
	let n = t.teaser, r = e.senderName(n), i = (n.body_text || n.body_html.replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim();
	return /* @__PURE__ */ Q("div", {
		class: "teaser",
		children: [/* @__PURE__ */ Q("button", {
			class: "teaser-main",
			onClick: () => e.openTeaser(),
			"aria-label": W("newMessage", {
				name: r,
				text: i.slice(0, 200)
			}),
			children: [/* @__PURE__ */ Q("span", {
				class: "teaser-who",
				children: r
			}), /* @__PURE__ */ Q("span", {
				class: "teaser-text",
				children: i || W("conversation")
			})]
		}), /* @__PURE__ */ Q("button", {
			class: "teaser-x",
			"aria-label": W("dismiss"),
			onClick: () => e.dismissTeaser(),
			onKeyDown: (t) => {
				t.key === "Escape" && e.dismissTeaser();
			},
			children: hr(14)
		})]
	}, n.id);
}
function Di(e) {
	let t = e == null ? void 0 : e.trim();
	return !t || Oi.has(t.toLowerCase()) ? W("greeting") : t;
}
var Oi = /* @__PURE__ */ new Set(["hi there. how can we help?", "hi there! how can we help?"]);
function ki({ cfg: e }) {
	let t = Si(e);
	return /* @__PURE__ */ Q("span", {
		class: "ws-glyph",
		"aria-hidden": "true",
		children: e != null && e.avatar_url ? /* @__PURE__ */ Q("img", {
			src: e.avatar_url,
			alt: "",
			referrerpolicy: "no-referrer"
		}) : t.charAt(0).toUpperCase()
	});
}
function Ai({ c: e }) {
	var t, n, r;
	let i = Bn(e.store), a = i.config, o = i.conversations, [s, c] = J(!1), l = fr(o == null ? [] : o), u = (t = a == null ? void 0 : a.team) == null ? [] : t, d = a != null && a.ai_answers ? xi(a) : null, f = !!i.session, p = (n = a == null ? void 0 : a.suggestions) == null ? [] : n, m = (r = a == null ? void 0 : a.topics) == null ? [] : r, h = (a == null ? void 0 : a.site_name) || "opendesk", g = /* @__PURE__ */ Q(b, { children: [h === "opendesk" && /* @__PURE__ */ Q(zr, {}), W("poweredBy").replace("opendesk", () => h)] });
	return /* @__PURE__ */ Q(b, { children: [
		/* @__PURE__ */ Q("div", {
			class: "head home",
			children: [
				/* @__PURE__ */ Q("div", {
					class: "head-row",
					children: [/* @__PURE__ */ Q("div", {
						class: "ws",
						children: [/* @__PURE__ */ Q(ki, { cfg: a }), /* @__PURE__ */ Q("span", {
							class: "ws-name",
							children: Si(a)
						})]
					}), /* @__PURE__ */ Q("button", {
						class: "icon-btn",
						"aria-label": W("closeChat"),
						onClick: () => e.close(),
						children: hr()
					})]
				}),
				/* @__PURE__ */ Q("div", {
					class: "greet",
					dir: "auto",
					children: Di(a == null ? void 0 : a.greeting)
				}),
				/* @__PURE__ */ Q("div", {
					class: "sub-row",
					children: [/* @__PURE__ */ Q(ii, {
						team: u,
						bot: d,
						size: 22
					}), /* @__PURE__ */ Q("span", {
						class: "sub",
						children: Ci(a)
					})]
				})
			]
		}),
		/* @__PURE__ */ Q("div", {
			class: "body",
			children: /* @__PURE__ */ Q("div", {
				class: "home-body",
				children: [
					i.verify.merged !== null && /* @__PURE__ */ Q(Ri, {
						c: e,
						s: i
					}),
					(a == null ? void 0 : a.open) === !1 && !(i.error && !i.session) && /* @__PURE__ */ Q(Fi, { cfg: a }),
					i.error && !i.session ? /* @__PURE__ */ Q("div", {
						class: "empty",
						children: [/* @__PURE__ */ Q("b", { children: W("unavailable") }), W("unavailableHint")]
					}) : m.length > 0 ? /* @__PURE__ */ Q("div", {
						class: "card",
						children: [/* @__PURE__ */ Q("div", {
							class: "card-h",
							id: "od-topics-h",
							children: W("topicsTitle")
						}), /* @__PURE__ */ Q(Ni, {
							topics: m,
							labelledBy: "od-topics-h",
							disabled: !f,
							onPick: (t) => e.newConversation(t)
						})]
					}) : /* @__PURE__ */ Q("button", {
						class: "primary start",
						disabled: !f,
						onClick: () => e.newConversation(),
						children: [/* @__PURE__ */ Q("span", { children: W("sendMessage") }), /* @__PURE__ */ Q("span", {
							class: "start-ic flip",
							children: /* @__PURE__ */ Q(xr, {})
						})]
					}),
					p.length > 0 && /* @__PURE__ */ Q("div", {
						class: "suggest",
						role: "group",
						"aria-label": W("suggested"),
						children: p.map((t, n) => /* @__PURE__ */ Q("button", {
							class: "sugg",
							style: { "--i": n },
							disabled: !f,
							onClick: () => void e.startWith(t),
							dir: "auto",
							children: t
						}, t))
					}),
					o === null ? i.booting && /* @__PURE__ */ Q("div", {
						class: "card",
						"aria-busy": "true",
						children: [/* @__PURE__ */ Q("div", {
							class: "skel",
							style: { width: "40%" }
						}), /* @__PURE__ */ Q("div", {
							class: "skel",
							style: { width: "75%" }
						})]
					}) : o.length > 0 ? /* @__PURE__ */ Q("div", {
						class: "card",
						children: [
							/* @__PURE__ */ Q("div", {
								class: "card-h",
								children: W(s ? "allConversations" : "yourConversations")
							}),
							(s ? dr(o) : l.shown).map((t) => /* @__PURE__ */ Q("button", {
								class: "conv",
								onClick: () => void e.openConversation(t.id),
								children: [/* @__PURE__ */ Q("span", {
									class: `dot${lr(t) ? "" : " open"}`,
									"aria-hidden": "true"
								}), /* @__PURE__ */ Q("span", {
									class: "conv-main",
									children: [/* @__PURE__ */ Q("span", {
										class: "conv-top",
										children: [/* @__PURE__ */ Q("span", {
											class: `conv-subject${t.unread ? " unread" : ""}`,
											children: t.subject || W("conversation")
										}), /* @__PURE__ */ Q("span", {
											class: "time",
											children: St(t.last_message_at)
										})]
									}), /* @__PURE__ */ Q("span", {
										class: "conv-prev",
										children: i.typing[t.id] ? W("typing", { name: i.typing[t.id] }) : t.last_message_preview
									})]
								})]
							}, t.id)),
							(s || l.hidden > 0) && /* @__PURE__ */ Q("button", {
								type: "button",
								class: "link-row more",
								onClick: () => c(!s),
								children: W(s ? "backHome" : "olderConversations")
							})
						]
					}) : null,
					(a == null ? void 0 : a.help_center_url) && /* @__PURE__ */ Q("div", {
						class: "card",
						children: /* @__PURE__ */ Q("a", {
							class: "link-row",
							href: a.help_center_url,
							target: "_blank",
							rel: "noopener noreferrer",
							children: [W("searchHelp"), /* @__PURE__ */ Q("span", {
								class: "flip",
								children: /* @__PURE__ */ Q(br, {})
							})]
						})
					})
				]
			})
		}),
		a != null && a.site_url ? /* @__PURE__ */ Q("a", {
			class: "foot",
			href: a.site_url,
			target: "_blank",
			rel: "noopener noreferrer",
			children: g
		}) : /* @__PURE__ */ Q("span", {
			class: "foot",
			children: g
		})
	] });
}
function ji({ c: e, files: t, setFiles: n, addFiles: r, fileNote: i, setFileNote: a }) {
	var o, s, c, l, u, d, f, p;
	let m = Bn(e.store), h = m.config, g = xi(h), _ = (o = m.active) == null ? Vn : o, v = m.messages[_], y = (s = m.conversations) == null ? void 0 : s.find((e) => e.id === m.active), x = m.active ? m.typing[m.active] : void 0, S = e.needsEmail(), C = e.needsTopic(), w = !m.active && m.topic ? h == null || (c = h.topics) == null ? void 0 : c.find((e) => e.id === m.topic) : void 0, T = !!m.active && ((y == null ? void 0 : y.ai_handoff) === !0 || m.handoff[m.active] === "done"), E = dt({
		aiAnswers: (h == null ? void 0 : h.ai_answers) === !0,
		conversation: y,
		handedOff: T,
		msgs: v == null ? [] : v
	}), D = m.active ? kt(m.live, m.active) : [], O = D.some((e) => e.phase !== "leaving"), k = D.some((e) => e.phase === "typing" || e.phase === "streaming"), A = m.active ? m.awaiting[m.active] : void 0, [j, M] = J(Date.now()), N = v == null ? void 0 : v[v.length - 1], P = !!(N != null && N.ai_action) && (N.ai_action.status !== "pending" || !!((l = m.actions[N.ai_action.id]) != null && l.status)), F = E && !!N && A !== void 0 && j - A < _i && !x && !D.length && (N.direction === "inbound" || P);
	Y(() => {
		if (A === void 0) return;
		M(Date.now());
		let e = A + _i - Date.now();
		if (e <= 0) return;
		let t = setTimeout(() => M(Date.now()), e + 20);
		return () => clearTimeout(t);
	}, [A]);
	let ee = Mi(_, v), te = F || k ? "thinking" : ee ? "happy" : void 0, ne = v ? ft(v) : null, I = [];
	(v == null ? [] : v).forEach((t, n) => {
		var r, i, a;
		let o = v[n - 1], s = t.direction === "inbound", c = st(t), l = !o || new Date(o.created_at).toDateString() !== new Date(t.created_at).toDateString(), u = !!o && !l && !c && !st(o) && o.direction === t.direction && o.author.type === t.author.type && ((r = o.author.user) == null ? void 0 : r.id) === ((i = t.author.user) == null ? void 0 : i.id) && Date.parse(t.created_at) - Date.parse(o.created_at) < 3e5, d = c && m.active && t.id === (ne == null ? void 0 : ne.id) && E && !O && n === v.length - 1 ? m.handoff[m.active] === "failed" ? "failed" : m.handoff[m.active] === "pending" ? "pending" : "idle" : null;
		I.push(/* @__PURE__ */ Q(b, { children: [l ? /* @__PURE__ */ Q("div", {
			class: "day",
			children: wt(t.created_at)
		}) : null, c ? /* @__PURE__ */ Q(ci, {
			c: e,
			m: t,
			convId: m.active,
			bot: g,
			offer: d,
			swapped: !!m.swapped[t.id],
			rating: t.id in m.ratings ? m.ratings[t.id] : (a = t.ai_rating) == null ? null : a,
			action: t.ai_action ? m.actions[t.ai_action.id] : void 0,
			landed: t.id === ee
		}) : /* @__PURE__ */ Q(oi, {
			m: t,
			me: s,
			grouped: u,
			onRetry: () => void e.retry(_, t.id)
		})] }, t.id));
	}), D.forEach((e, t) => I.push(/* @__PURE__ */ Q(mi, {
		r: e,
		bot: g
	}, t === 0 ? "ai-live" : `live-${e.id}`))), F && I.push(/* @__PURE__ */ Q(mi, {
		r: yi((u = m.active) == null ? Vn : u),
		bot: g
	}, "ai-live"));
	let L = E ? {
		bot: g,
		team: []
	} : {
		bot: null,
		team: (d = h == null ? void 0 : h.team) == null ? [] : d
	}, re = h != null && h.ai_answers && g.greeting ? g.greeting : "", R = re && (!m.active || E || (v == null ? [] : v).some(st)) ? /* @__PURE__ */ Q(hi, {
		bot: g,
		text: re
	}, "greeting") : null;
	return /* @__PURE__ */ Q(b, { children: [
		/* @__PURE__ */ Q("div", {
			class: "head",
			"data-bot-state": E ? te : void 0,
			children: [
				/* @__PURE__ */ Q("button", {
					class: "icon-btn flip",
					"aria-label": W("back"),
					onClick: () => e.home(),
					children: /* @__PURE__ */ Q(gr, {})
				}),
				/* @__PURE__ */ Q(ii, {
					team: L.team,
					bot: L.bot,
					size: 26
				}),
				/* @__PURE__ */ Q("div", {
					class: "head-main",
					children: [/* @__PURE__ */ Q("div", {
						class: "title",
						children: (y == null ? void 0 : y.subject) || (m.active ? W("conversation") : Si(h))
					}), /* @__PURE__ */ Q("div", {
						class: "title-sub",
						children: E ? Ci(h) : y != null && y.subject || m.active ? Si(h) : Ci(h)
					})]
				}),
				/* @__PURE__ */ Q("button", {
					class: "icon-btn",
					"aria-label": W("closeChat"),
					onClick: () => e.close(),
					children: hr()
				})
			]
		}),
		/* @__PURE__ */ Q(Ii, {
			watch: `${_}:${(f = v == null ? void 0 : v.length) == null ? -1 : f}:${I.length}:${C}:${!!m.queued}`,
			children: [
				S ? /* @__PURE__ */ Q(Li, { c: e }) : /* @__PURE__ */ Q(Ri, {
					c: e,
					s: m
				}),
				m.queued && /* @__PURE__ */ Q("div", {
					class: "thread queued",
					children: /* @__PURE__ */ Q("div", {
						class: "row me is-pending",
						children: /* @__PURE__ */ Q("div", {
							class: "msg",
							dir: "auto",
							children: m.queued
						})
					})
				}),
				w && I.length === 0 && /* @__PURE__ */ Q("div", {
					class: "topic-row",
					children: /* @__PURE__ */ Q("span", {
						class: "topic-chip",
						children: [/* @__PURE__ */ Q("span", {
							dir: "auto",
							children: w.label
						}), /* @__PURE__ */ Q("button", {
							"aria-label": W("changeTopic"),
							title: W("changeTopic"),
							onClick: () => void e.pickTopic(null),
							children: hr(12)
						})]
					})
				}),
				v === void 0 ? /* @__PURE__ */ Q("div", {
					"aria-busy": "true",
					style: { paddingTop: "12px" },
					children: [/* @__PURE__ */ Q("div", {
						class: "skel",
						style: { width: "55%" }
					}), /* @__PURE__ */ Q("div", {
						class: "skel",
						style: {
							width: "35%",
							marginInlineStart: "auto"
						}
					})]
				}) : C && !S ? /* @__PURE__ */ Q(Pi, { c: e }) : I.length === 0 && !S && !m.queued ? R ? /* @__PURE__ */ Q("div", {
					class: "thread",
					children: R
				}) : (h == null ? void 0 : h.chat_welcome) === !1 ? null : /* @__PURE__ */ Q("div", {
					class: "empty",
					children: [/* @__PURE__ */ Q("b", {
						dir: "auto",
						children: Di(h == null ? void 0 : h.greeting)
					}), /* @__PURE__ */ Q("span", {
						class: "intro",
						dir: "auto",
						children: (h == null || (p = h.intro) == null ? void 0 : p.trim()) || W("emptyHint")
					})]
				}) : I.length > 0 ? /* @__PURE__ */ Q("div", {
					class: "thread",
					children: [R, I]
				}) : null,
				T && v && !lt(v) && /* @__PURE__ */ Q(gi, {}),
				x && /* @__PURE__ */ Q("div", {
					class: "typing",
					role: "status",
					"aria-label": W("typing", { name: x }),
					children: [/* @__PURE__ */ Q(ti, {}), /* @__PURE__ */ Q("span", {
						"aria-hidden": "true",
						children: x
					})]
				})
			]
		}),
		(h == null ? void 0 : h.open) === !1 && /* @__PURE__ */ Q(Fi, {
			cfg: h,
			bar: !0
		}),
		/* @__PURE__ */ Q(Bi, {
			c: e,
			files: t,
			setFiles: n,
			addFiles: r,
			fileNote: i,
			setFileNote: a,
			disabled: S || C || !m.session,
			hint: S ? W("placeholderEmail") : C ? W("placeholderTopic") : void 0,
			focusOn: m.preview || m.active ? null : m.topic
		})
	] });
}
function Mi(e, t) {
	let n = X({
		key: e,
		ids: null
	}), [r, i] = J(null);
	return Y(() => {
		let r = n.current, a = t ? new Set(t.filter(st).map((e) => e.id)) : null;
		if (n.current = {
			key: e,
			ids: a
		}, !a || r.key !== e || !r.ids) return;
		let o = [...a].reverse().find((e) => !r.ids.has(e));
		o && i(o);
	}, [e, t]), Y(() => {
		if (!r) return;
		let e = setTimeout(() => i(null), vi);
		return () => clearTimeout(e);
	}, [r]), r;
}
function Ni({ topics: e, onPick: t, disabled: n, labelledBy: r }) {
	return /* @__PURE__ */ Q("div", {
		class: "topics",
		role: "group",
		"aria-labelledby": r,
		onKeyDown: (e) => {
			var t;
			let n = {
				ArrowDown: 1,
				ArrowRight: 1,
				ArrowUp: -1,
				ArrowLeft: -1
			};
			if (!(e.key in n) && e.key !== "Home" && e.key !== "End") return;
			let r = Array.from(e.currentTarget.querySelectorAll("button:not(:disabled)")), i = r.indexOf(e.target);
			if (i < 0 || !r.length) return;
			e.preventDefault();
			let a = (t = n[e.key]) == null ? 0 : t, o = (e.key === "ArrowLeft" || e.key === "ArrowRight") && yt() ? -1 : 1;
			r[e.key === "Home" ? 0 : e.key === "End" ? r.length - 1 : (i + a * o + r.length) % r.length].focus();
		},
		children: e.map((e, r) => /* @__PURE__ */ Q("button", {
			class: "topic",
			style: { "--i": r },
			disabled: n,
			onClick: () => t(e.id),
			children: [/* @__PURE__ */ Q("span", {
				dir: "auto",
				children: e.label
			}), /* @__PURE__ */ Q("span", {
				class: "topic-ic flip",
				"aria-hidden": "true",
				children: /* @__PURE__ */ Q(xr, {})
			})]
		}, e.id))
	});
}
function Pi({ c: e }) {
	var t, n;
	let r = Bn(e.store), i = X(null);
	return Y(() => {
		if (r.preview) return;
		let e = requestAnimationFrame(() => {
			var e;
			return (e = i.current) == null || (e = e.querySelector(".topic:not(:disabled)")) == null ? void 0 : e.focus({ preventScroll: !0 });
		});
		return () => cancelAnimationFrame(e);
	}, []), /* @__PURE__ */ Q("div", {
		class: "picker",
		ref: i,
		children: [
			/* @__PURE__ */ Q("b", {
				id: "od-pick-h",
				children: W("topicsTitle")
			}),
			/* @__PURE__ */ Q("p", { children: W("topicsHint") }),
			/* @__PURE__ */ Q("div", {
				class: "card",
				children: /* @__PURE__ */ Q(Ni, {
					topics: (t = (n = r.config) == null ? void 0 : n.topics) == null ? [] : t,
					labelledBy: "od-pick-h",
					disabled: !r.session,
					onPick: (t) => void e.pickTopic(t)
				})
			})
		]
	});
}
function Fi({ cfg: e, bar: t }) {
	var n;
	let r = ((n = e.offline_message) == null ? void 0 : n.trim()) || W("offlineDefault");
	return /* @__PURE__ */ Q("div", {
		class: t ? "away bar" : "away",
		role: "status",
		children: [/* @__PURE__ */ Q("span", {
			class: "away-ic",
			"aria-hidden": "true",
			children: Nr(t ? 12 : 14)
		}), /* @__PURE__ */ Q("span", {
			class: "away-text",
			dir: "auto",
			title: t ? r : void 0,
			children: r
		})]
	});
}
function Ii({ watch: e, children: t }) {
	let n = X(null), r = X(null), i = X(!0), [a, o] = J(!1), s = X(!0), c = (e) => {
		let t = n.current;
		t && (e && !ei() && typeof t.scrollTo == "function" ? t.scrollTo({
			top: t.scrollHeight,
			behavior: "smooth"
		}) : t.scrollTop = t.scrollHeight);
	};
	return On(() => {
		s.current || i.current ? c(!s.current) : o(!0), s.current = !1;
	}, [e]), Y(() => {
		let e = r.current;
		if (!e || typeof ResizeObserver > "u") return;
		let t = new ResizeObserver(() => {
			i.current && c(!1);
		});
		return t.observe(e), () => t.disconnect();
	}, []), /* @__PURE__ */ Q("div", {
		class: "body",
		ref: n,
		onScroll: () => {
			let e = n.current;
			e && (i.current = e.scrollHeight - e.scrollTop - e.clientHeight < 48, i.current && a && o(!1));
		},
		children: [/* @__PURE__ */ Q("div", {
			ref: r,
			class: "body-inner",
			children: t
		}), a && /* @__PURE__ */ Q("button", {
			class: "jump",
			"aria-label": W("jumpLatest"),
			onClick: () => {
				i.current = !0, o(!1), c(!0);
			},
			children: /* @__PURE__ */ Q(yr, {})
		})]
	});
}
function Li({ c: e }) {
	let [t, n] = J(""), [r, i] = J(""), [a, o] = J(null), [s, c] = J(!1);
	return /* @__PURE__ */ Q("form", {
		class: "capture",
		onSubmit: async (n) => {
			if (n.preventDefault(), !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(r.trim())) return o(W("invalidEmail"));
			c(!0), o(null);
			try {
				await e.captureEmail(t.trim(), r.trim());
			} catch {
				o(W("saveFailed"));
			} finally {
				c(!1);
			}
		},
		children: [
			/* @__PURE__ */ Q("p", { children: W("captureHint") }),
			/* @__PURE__ */ Q("input", {
				class: "field",
				placeholder: W("name"),
				"aria-label": W("name"),
				value: t,
				onInput: (e) => n(e.currentTarget.value),
				autocomplete: "name"
			}),
			/* @__PURE__ */ Q("input", {
				class: "field",
				type: "email",
				placeholder: W("emailPlaceholder"),
				"aria-label": W("email"),
				dir: "ltr",
				value: r,
				onInput: (e) => i(e.currentTarget.value),
				autocomplete: "email",
				required: !0
			}),
			a && /* @__PURE__ */ Q("div", {
				class: "err",
				children: a
			}),
			/* @__PURE__ */ Q("button", {
				class: "primary",
				type: "submit",
				disabled: s,
				style: { height: "36px" },
				children: W(s ? "saving" : "continue")
			})
		]
	});
}
function Ri({ c: e, s: t }) {
	var n, r;
	let i = (n = t.session) == null ? void 0 : n.verification, a = t.verify, [o, s] = J(Date.now()), c = i != null && i.resend_at ? Date.parse(i.resend_at) : 0;
	if (Y(() => {
		let e = c - Date.now();
		if (e <= 0) return;
		let t = setTimeout(() => s(Date.now()), e + 50);
		return () => clearTimeout(t);
	}, [c]), a.closed || t.preview) return null;
	let l = /* @__PURE__ */ Q("button", {
		class: "icon-btn verify-x",
		"aria-label": W("dismiss"),
		onClick: () => e.closeVerifyNotice(),
		children: hr(13)
	});
	if (a.merged !== null) return /* @__PURE__ */ Q("div", {
		class: "verify ok merged",
		role: "status",
		"data-testid": "verify-merged",
		children: [
			/* @__PURE__ */ Q("span", {
				class: "verify-ic",
				"aria-hidden": "true",
				children: Ar(13)
			}),
			/* @__PURE__ */ Q("span", {
				class: "verify-text",
				children: [/* @__PURE__ */ Q("b", { children: W("verifiedNow") }), /* @__PURE__ */ Q("span", {
					dir: "auto",
					children: W("verifiedMerged", { email: a.merged })
				})]
			}),
			l
		]
	});
	if ((i == null ? void 0 : i.status) === "verified") return a.verifiedNow ? /* @__PURE__ */ Q("div", {
		class: "verify ok",
		role: "status",
		"data-testid": "verify-done",
		children: [
			/* @__PURE__ */ Q("span", {
				class: "verify-ic",
				"aria-hidden": "true",
				children: Ar(13)
			}),
			/* @__PURE__ */ Q("span", {
				class: "verify-text",
				children: /* @__PURE__ */ Q("b", { children: W("verifiedNow") })
			}),
			l
		]
	}) : null;
	if ((i == null ? void 0 : i.status) !== "unverified" || !i.sent_at && !a.note) return null;
	let u = !!i.sent_at, d = c > Math.max(o, Date.now()), f = a.note === "resent" ? W("verifyResent") : a.note === "wait" ? W("verifyWait") : a.note === "failed" ? W("verifyFailed") : null;
	return /* @__PURE__ */ Q("div", {
		class: "verify",
		role: "status",
		"data-testid": "verify-notice",
		children: [
			/* @__PURE__ */ Q("span", {
				class: "verify-ic",
				"aria-hidden": "true",
				children: Mr(14)
			}),
			/* @__PURE__ */ Q("div", {
				class: "verify-text",
				children: [
					/* @__PURE__ */ Q("b", { children: W(u ? "verifyThanks" : "verifyNotSent") }),
					u && /* @__PURE__ */ Q("span", {
						dir: "auto",
						children: W("verifySent", { email: (r = i.email) == null ? "" : r })
					}),
					/* @__PURE__ */ Q("div", {
						class: "verify-row",
						children: [/* @__PURE__ */ Q("button", {
							class: "btn ghost",
							disabled: a.busy || d,
							"aria-busy": a.busy ? "true" : void 0,
							onClick: () => void e.requestVerification(u),
							children: W(u ? "verifyResend" : "verifySend")
						}), f && /* @__PURE__ */ Q("span", {
							class: a.note === "resent" ? "verify-note is-ok" : "verify-note",
							children: f
						})]
					})
				]
			}),
			l
		]
	});
}
var zi = 120;
function Bi({ c: e, files: t, setFiles: n, addFiles: r, fileNote: i, setFileNote: a, disabled: o, hint: s, focusOn: c }) {
	var l, u;
	let [d, f] = J(""), [p, m] = J(30), h = X(null), g = X(null), _ = X(null), v = Bn(e.store).config, y = Ze(v), x = (l = v == null ? void 0 : v.voice_max_seconds) == null ? 60 : l, [S, C] = J(null), w = Qr(x, C), T = w.phase === "recording", E = (v == null ? void 0 : v.voice_messages) === !0 && Wr(), D = !o && !T && (!!d.trim() || t.length > 0 || !!S);
	Y(() => () => S && URL.revokeObjectURL(S.url), [S]), Y(() => {
		var e;
		c && !o && ((e = h.current) == null || e.focus({ preventScroll: !0 }));
	}, [c, o]), On(() => {
		let e = g.current;
		e && (e.value = d, m(Math.max(30, Math.min(e.scrollHeight, zi))));
	}, [d]);
	let O = () => {
		var r;
		D && (e.send(d, S ? [...t, S.file] : t), f(""), n([]), C(null), a(""), (r = h.current) == null || r.focus());
	};
	return /* @__PURE__ */ Q("div", {
		class: "composer",
		children: [
			(i || w.error) && /* @__PURE__ */ Q("div", {
				class: "err",
				role: "alert",
				children: w.error || i
			}),
			S && /* @__PURE__ */ Q("div", {
				class: "pending-voice",
				children: /* @__PURE__ */ Q($r, {
					src: S.url,
					seconds: S.seconds,
					action: /* @__PURE__ */ Q("button", {
						class: "voice-del",
						"aria-label": W("deleteRecording"),
						onClick: () => C(null),
						children: /* @__PURE__ */ Q(Er, {})
					})
				})
			}),
			t.length > 0 && /* @__PURE__ */ Q("div", {
				class: "pending-files",
				children: t.map((e, r) => /* @__PURE__ */ Q("span", {
					class: "chip",
					children: [
						/* @__PURE__ */ Q(Dr, {}),
						/* @__PURE__ */ Q("span", { children: e.name }),
						/* @__PURE__ */ Q("button", {
							"aria-label": W("removeFile", { name: e.name }),
							onClick: () => n(t.filter((e, t) => t !== r)),
							children: hr(12)
						})
					]
				}, `${e.name}-${r}`))
			}),
			/* @__PURE__ */ Q("div", {
				class: `cbar${o ? " off" : ""}${y && !T ? " lead" : ""}${T ? " rec" : ""}`,
				children: [
					y && !T && /* @__PURE__ */ Q(b, { children: [/* @__PURE__ */ Q("input", {
						ref: _,
						type: "file",
						multiple: !0,
						hidden: !0,
						accept: (v == null || (u = v.attachment_extensions) == null ? void 0 : u.join(",")) || void 0,
						onChange: (e) => {
							r(e.currentTarget.files), e.currentTarget.value = "";
						}
					}), /* @__PURE__ */ Q("button", {
						class: "icon-btn",
						"aria-label": W("attach"),
						disabled: o,
						onClick: () => {
							var e;
							return (e = _.current) == null ? void 0 : e.click();
						},
						children: /* @__PURE__ */ Q(_r, {})
					})] }),
					T && /* @__PURE__ */ Q("button", {
						class: "icon-btn",
						"aria-label": W("cancelRecording"),
						onClick: w.cancel,
						children: hr(16)
					}),
					T ? /* @__PURE__ */ Q("div", {
						class: "rec-bar",
						role: "timer",
						"aria-label": W("recording"),
						children: [
							/* @__PURE__ */ Q("span", {
								class: "rec-dot",
								"aria-hidden": "true"
							}),
							/* @__PURE__ */ Q("span", {
								class: "rec-time",
								children: qr(w.elapsed)
							}),
							w.levels ? /* @__PURE__ */ Q("div", {
								class: "rec-wave",
								"aria-hidden": "true",
								children: w.levels.map((e, t) => /* @__PURE__ */ Q("span", { style: { height: `${Math.max(14, e * 100)}%` } }, t))
							}) : /* @__PURE__ */ Q("div", {
								class: "rec-track",
								"aria-hidden": "true",
								children: /* @__PURE__ */ Q("span", { style: { width: `${Math.min(100, w.elapsed / x * 100)}%` } })
							}),
							/* @__PURE__ */ Q("span", {
								class: "rec-max",
								children: qr(x)
							})
						]
					}) : /* @__PURE__ */ Q("div", {
						class: "input-wrap",
						children: [/* @__PURE__ */ Q("textarea", {
							ref: h,
							class: "input",
							rows: 1,
							value: d,
							style: {
								height: `${p}px`,
								overflowY: p >= zi ? "auto" : "hidden"
							},
							disabled: o,
							placeholder: o ? s == null ? W("placeholder") : s : W("placeholder"),
							"aria-label": W("message"),
							dir: "auto",
							onInput: (t) => {
								f(t.currentTarget.value), e.typing();
							},
							onKeyDown: (e) => {
								e.key === "Enter" && !e.shiftKey && !e.isComposing && (e.preventDefault(), O());
							},
							onPaste: (e) => {
								var t;
								let n = (t = e.clipboardData) == null ? void 0 : t.files;
								y && n && n.length && (e.preventDefault(), r(n));
							}
						}), /* @__PURE__ */ Q("textarea", {
							ref: g,
							class: "input mirror",
							rows: 1,
							tabIndex: -1,
							"aria-hidden": "true",
							disabled: !0
						})]
					}),
					T ? /* @__PURE__ */ Q("button", {
						class: "rec-stop",
						"aria-label": W("stopRecording"),
						onClick: w.stop,
						children: /* @__PURE__ */ Q(Cr, {})
					}) : E && !S && /* @__PURE__ */ Q("button", {
						class: "icon-btn",
						"aria-label": W("recordVoice"),
						disabled: o || w.phase === "asking",
						onClick: () => void w.start(),
						children: /* @__PURE__ */ Q(Sr, {})
					}),
					!T && /* @__PURE__ */ Q("button", {
						class: `send${D ? " ready" : ""}`,
						"aria-label": W("send"),
						disabled: !D,
						onClick: O,
						children: /* @__PURE__ */ Q(vr, {})
					})
				]
			})
		]
	});
}
// widget/src/preview.tsx
function Vi(e, t) {
	var n;
	let r = { ...t }, i = !0, a = document.createElement("div");
	a.setAttribute("data-opendesk-preview", ""), a.style.cssText = "position:absolute;inset:0;overflow:hidden;transform:translateZ(0);contain:layout paint;border-radius:inherit;", getComputedStyle(e).position === "static" && (e.style.position = "relative"), e.appendChild(a);
	let o = a.attachShadow({ mode: "open" }), s = document.createElement("style");
	s.textContent = cr, o.appendChild(s);
	let c = document.createElement("div");
	o.appendChild(c);
	let l = ar({
		seed: t.autoplay ? "empty" : "preview",
		latency: 60,
		bot: null
	}), u = new zn({
		preview: !0,
		dark: (n = t.dark) == null ? null : n
	}), d = new qn({
		base: "https://preview.invalid",
		key: "wk_preview",
		fetcher: l.fetch,
		socketFactory: l.socket,
		persist: !1,
		store: u
	}), f = (e) => {
		d.setConfig(e);
		let t = u.get().config;
		t && nt(a, t);
	}, p = !1, m = (e) => {
		e === "launcher" ? u.set({ open: !1 }) : e === "home" ? u.set({
			open: !0,
			view: "home",
			active: null
		}) : e === "new" ? (u.set({ open: !0 }), d.newConversation()) : (u.set({
			open: !0,
			view: "thread",
			active: l.showcaseId
		}), p && d.openConversation(l.showcaseId).then(() => i && l.playShowcase()));
	}, h = t.autoplay ? Ui(e, a, o, d, u, () => i) : null;
	return f(r.config), h || m(r.scene), R(/* @__PURE__ */ Q(Ti, { c: d }), c), d.boot(r.config).then(() => {
		i && (p = !0, f(r.config), h ? h.start() : m(r.scene));
	}), {
		update(e) {
			var t;
			if (!i) return;
			let n = r;
			r = {
				...r,
				...Object.fromEntries(Object.entries(e).filter(([, e]) => e !== void 0))
			}, e.config && e.config !== n.config && f(e.config), "dark" in e && u.set({ dark: (t = e.dark) == null ? null : t }), e.scene && e.scene !== n.scene && m(e.scene);
		},
		destroy() {
			i && (i = !1, h == null || h.stop(), R(null, c), d.stop(), l.dispose(), a.remove());
		}
	};
}
var Hi = {
	pick: "Change my delivery address",
	order: "It's order #4821, please send it to 22 Baker Street, London."
};
function Ui(e, t, n, r, i, a) {
	let o = 0, s = !1, c = !1, l, u = /* @__PURE__ */ new Set(), d = new IntersectionObserver(([e]) => {
		s = e.isIntersecting, s && u.forEach((e) => e());
	});
	d.observe(e);
	class f extends Error {}
	class p extends Error {}
	let m = (e) => {
		if (e !== o || !a()) throw new f();
	}, h = async (e, t) => {
		m(e), s || await new Promise((e) => u.add(function t() {
			u.delete(t), e();
		})), await new Promise((e) => setTimeout(e, t)), m(e);
	}, g = (e, t, n = 15e3) => new Promise((r, s) => {
		let c = () => {
			if (e !== o || !a()) return l(new f());
			t() && l();
		}, l = (e) => {
			u(), clearInterval(d), clearTimeout(m), e ? s(e) : r();
		}, u = i.subscribe(c), d = setInterval(c, 120), m = setTimeout(() => l(new p()), n);
		c();
	}), _ = (e) => n.querySelector(e), v = () => {
		let e = i.get();
		return Object.keys(e.live.replies).length === 0 && Object.keys(e.awaiting).length === 0;
	};
	async function y(e) {
		var t;
		await h(e, 900), r.open(), await g(e, () => !!_(".sugg:not(:disabled)")), await h(e, 1700);
		let i = [...n.querySelectorAll(".sugg")].find((e) => {
			var t;
			return ((t = e.textContent) == null ? void 0 : t.trim()) === Hi.pick;
		});
		i == null || i.click(), await h(e, 400);
		let a = _(".picker .topic:not(:disabled)");
		a && (await h(e, 900), a.click(), await h(e, 400)), await g(e, v), await h(e, 900);
		let o = _("textarea.input:not(.mirror)");
		if (!o) throw new f();
		for (let t = 1; t <= Hi.order.length; t++) o.value = Hi.order.slice(0, t), o.dispatchEvent(new Event("input", { bubbles: !0 })), await h(e, 26 + t * 17 % 40);
		await h(e, 350), o.value = "", o.dispatchEvent(new Event("input", { bubbles: !0 })), r.send(Hi.order, []), await g(e, () => !!_(".btn.solid:not(:disabled)"), 2e4), await h(e, 2200), (t = _(".btn.solid:not(:disabled)")) == null || t.click(), await h(e, 400), await g(e, v), await h(e, 4200), r.close(), await h(e, 600), r.home(), await h(e, 2200);
	}
	async function b() {
		let e = ++o;
		for (;;) try {
			await y(e);
		} catch (e) {
			if (e instanceof f) return;
			if (!(e instanceof p)) throw e;
			r.close(), r.home();
		}
	}
	let x = (e) => {
		e.isTrusted && e.composedPath()[0] !== t && (c || (c = !0, o++), S());
	}, S = () => {
		clearTimeout(l), l = setTimeout(function e() {
			a() && (i.get().open ? l = setTimeout(e, 8e3) : (c = !1, r.home(), b()));
		}, 9e3);
	};
	return t.addEventListener("pointerdown", x, !0), t.addEventListener("keydown", x, !0), {
		start() {
			var e, t;
			(e = (t = window).matchMedia) != null && e.call(t, "(prefers-reduced-motion: reduce)").matches ? r.open() : b();
		},
		stop() {
			o++, clearTimeout(l), d.disconnect(), u.clear();
		}
	};
}
export { ir as demoConfig, Vi as mountPreview };
