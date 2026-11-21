export interface Account {
  id: string
  name: string
  email: string
}

export interface Session {
  accessToken: string
  user: Account
}
