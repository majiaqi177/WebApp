import assert from 'node:assert/strict'

const base = process.env.SHOP_TEST_URL ?? 'http://127.0.0.1:8080'
const salesUsername = process.env.SHOP_TEST_SALES_USERNAME
const salesPassword = process.env.SHOP_TEST_SALES_PASSWORD
assert(salesUsername && salesPassword, 'Set SHOP_TEST_SALES_USERNAME and SHOP_TEST_SALES_PASSWORD')

class Browser {
  cookie = ''
  token = ''

  async request(path, { fields, status = 200, csrf = true } = {}) {
    const headers = this.cookie ? { cookie: this.cookie } : {}
    const form = fields && new URLSearchParams(csrf ? { ...fields, _csrf: this.token } : fields)
    const response = await fetch(new URL(path, base), {
      method: form ? 'POST' : 'GET', body: form, headers, redirect: 'manual',
    })
    for (const cookie of response.headers.getSetCookie()) {
      if (cookie.startsWith('JSESSIONID=')) this.cookie = cookie.split(';')[0]
    }
    const html = await response.text()
    assert.equal(response.status, status, path + ' responded with ' + response.status)
    const token = html.match(/name="_csrf"[^>]*value="([^"]+)"/)?.[1]
    if (token) this.token = token
    return { html, location: response.headers.get('location') }
  }

  async login(username, password) {
    await this.request('/login')
    const response = await this.request('/login', { fields: { username, password }, status: 302 })
    assert(!response.location.includes('error'), 'Login succeeded')
  }
}

const stamp = Date.now().toString(36)
const buyerName = 'smoke_' + stamp
const buyerPassword = 'course-test-' + stamp
const buyer = new Browser()
const sales = new Browser()
const outsider = new Browser()

assert.match((await buyer.request('/')).html, /华工文具店/)
assert.match((await buyer.request('/?q=方格')).html, /A5 方格本/)
assert.doesNotMatch((await buyer.request('/?q=方格')).html, /迷你订书机/)
await buyer.request('/register')
const registered = await buyer.request('/register', {
  fields: { username: buyerName, email: buyerName + '@example.test', password: buyerPassword }, status: 302,
})
assert.match(registered.location, /registered/)
await buyer.login(buyerName, buyerPassword)
await buyer.request('/sales', { status: 403 })
await buyer.request('/products/1')
await buyer.request('/cart/items/1', { fields: { quantity: 2, increment: true }, csrf: false, status: 403 })
await buyer.request('/cart/items/1', { fields: { quantity: 2, increment: true }, status: 302 })
assert.match((await buyer.request('/cart')).html, /合计 ¥5\.00/)
const placed = await buyer.request('/orders', { fields: {}, status: 302 })
const buyerOrder = new URL(placed.location, base).pathname
const orderId = buyerOrder.split('/').pop()
assert.match((await buyer.request(buyerOrder)).html, /待付款/)

const outsiderName = 'other_' + stamp
await outsider.request('/register')
await outsider.request('/register', {
  fields: { username: outsiderName, email: outsiderName + '@example.test', password: buyerPassword }, status: 302,
})
await outsider.login(outsiderName, buyerPassword)
await outsider.request(buyerOrder, { status: 404 })

await sales.login(salesUsername, salesPassword)
await sales.request('/cart', { status: 403 })
const salesOrder = '/sales/orders/' + orderId
await sales.request(salesOrder)
await sales.request(salesOrder + '/ship', { fields: {}, status: 302 })
assert.match((await sales.request(salesOrder)).html, /订单付款后才能发货/)
await Promise.all([
  buyer.request(buyerOrder + '/pay', { fields: {}, status: 302 }),
  buyer.request(buyerOrder + '/pay', { fields: {}, status: 302 }),
])
assert.match((await buyer.request(buyerOrder)).html, /待发货/)

await sales.request(salesOrder + '/ship', { fields: {}, status: 302 })
await sales.request(salesOrder + '/ship', { fields: {}, status: 302 })
const shipped = await buyer.request(buyerOrder)
assert.match(shipped.html, /待收货/)
assert.equal([...shipped.html.matchAll(/主题 华工文具店发货确认/g)].length, 1)
assert.match(shipped.html, new RegExp(buyerName + '@example[.]test'))
await buyer.request(buyerOrder + '/receive', { fields: {}, status: 302 })
assert.match((await buyer.request(buyerOrder)).html, /已完成/)
assert.match((await buyer.request('/orders')).html, new RegExp(orderId))
assert.match((await sales.request('/sales/reports')).html, /黑色中性笔/)

const customerList = await sales.request('/sales/customers')
const customerPath = customerList.html.match(new RegExp('(/sales/customers/\\d+)">' + buyerName))?.[1]
assert(customerPath, 'Customer appears in management')
const activity = await sales.request(customerPath)
assert.match(activity.html, /浏览商品/)
assert.match(activity.html, /购买/)
assert.equal([...activity.html.matchAll(/>购买<\/td>/g)].length, 1)
await sales.request(customerPath + '/availability', { fields: { enabled: false }, status: 302 })
const blocked = await buyer.request('/orders', { status: 302 })
assert.match(blocked.location, /disabled/)
await sales.request(customerPath + '/availability', { fields: { enabled: true }, status: 302 })

const testProduct = '测试铅笔 ' + stamp
await sales.request('/sales/products/new')
const productForm = {
  name: testProduct, category: '书写用品', specification: 'HB', description: '自动验收用商品', price: '4.50', stock: '12',
}
await sales.request('/sales/products', { fields: productForm, status: 302 })
const productList = await sales.request('/sales/products')
const productRow = productList.html.match(new RegExp(testProduct + '[\\s\\S]*?(/sales/products/\\d+)/edit'))?.[1]
assert(productRow, 'New product appears in management')
await sales.request(productRow + '/edit')
await sales.request(productRow, { fields: { ...productForm, price: '4.80' }, status: 302 })
assert.match((await outsider.request('/?q=' + encodeURIComponent(testProduct))).html, /¥4\.80/)
await sales.request(productRow + '/availability', { fields: { active: false }, status: 302 })
assert.match((await outsider.request('/?q=' + encodeURIComponent(testProduct))).html, /没有找到/)

await outsider.request('/')
await outsider.request('/logout', { fields: {}, status: 302 })
const loggedOut = await outsider.request('/orders', { status: 302 })
assert.match(loggedOut.location, /login/)

console.log('PASS: catalog, registration, login/logout, CSRF, role and order isolation, cart, concurrent payment, shipping mail, receipt, sales reporting, customer logs and product CRUD')
console.log('Synthetic QA order:', orderId)
